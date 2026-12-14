#!/usr/bin/env python3
"""Turns an Old School cache in Jagex's disk layout into the flat layout the orbs tools read.

    python3 tools/models/disk2flat.py DISK_CACHE OUT_DIR
    python3 tools/models/disk2flat.py DISK_CACHE OUT_DIR --indexes 3,8,12,13

DISK_CACHE is a folder holding main_file_cache.dat2 and main_file_cache.idx0..idx255 - what
OpenRS2's disk.zip unpacks to under cache/. OUT_DIR gets one N.flatcache text file per index:

    protocol=P                      the index's reference table, read out of idx255
    revision=R
    compression=C
    crc=CRC
    named=true|false
    id=G                            then for every group, in id order:
    namehash=H
    revision=R
    crc=CRC
    contents=BASE64                 the group's container exactly as the disk stores it
    compression=C
    file=F=H                        one per file in the group, in id order

Every number is written unsigned, because that is how the readers compare them: a name hash
such as p11_full's is over 2^31, and orbs_reference.read_flat_named compares it unsigned.

Who reads it: tools/art/make_orbs.py, tools/clienttests/orbs_reference.py, orbs_cachefacts.py
and OrbsTest through run_orbstest.py and mutate_orbs.py, all as caches/osrs-2746 (DP_OSRS_CACHE).
The mutations nightly builds that folder with this, from OpenRS2's copy of cache 2746.

NOTHING IS TRUSTED ON THE WAY. Every group's CRC is checked against the one its reference table
gives, every sector header against the group and index it should belong to, and a group the
reference table lists but the disk lacks is an error too, so a truncated or corrupt download
stops here with exit 1 rather than becoming a test that reads garbage.
"""
import argparse
import base64
import bz2
import gzip
import mmap
import os
import sys
import zlib

SECTOR = 520


class Disk:
    def __init__(self, folder):
        self.folder = folder
        self.dat_f = open(os.path.join(folder, 'main_file_cache.dat2'), 'rb')
        self.dat = mmap.mmap(self.dat_f.fileno(), 0, access=mmap.ACCESS_READ)
        self.idx = {}

    def indexes(self):
        found = []
        for name in os.listdir(self.folder):
            if name.startswith('main_file_cache.idx'):
                n = name[len('main_file_cache.idx'):]
                if n.isdigit() and int(n) != 255:
                    found.append(int(n))
        return sorted(found)

    def _idx(self, index):
        if index not in self.idx:
            with open(os.path.join(self.folder, 'main_file_cache.idx%d' % index), 'rb') as f:
                self.idx[index] = f.read()
        return self.idx[index]

    def read(self, index, group):
        """A group's container as stored, or None if the disk has no entry for it."""
        idx = self._idx(index)
        p = group * 6
        if p + 6 > len(idx):
            return None
        size = int.from_bytes(idx[p:p + 3], 'big')
        sector = int.from_bytes(idx[p + 3:p + 6], 'big')
        if size == 0 or sector == 0:
            return None
        big = group > 0xFFFF
        head = 10 if big else 8
        out = bytearray()
        chunk = 0
        while len(out) < size:
            if sector == 0:
                raise ValueError('index %d group %d ends at sector 0 after %d of %d bytes'
                                 % (index, group, len(out), size))
            at = sector * SECTOR
            h = self.dat[at:at + head]
            if len(h) < head:
                raise ValueError('index %d group %d: sector %d is past the end of the data file'
                                 % (index, group, sector))
            if big:
                g, c, nxt, ix = (int.from_bytes(h[0:4], 'big'), int.from_bytes(h[4:6], 'big'),
                                 int.from_bytes(h[6:9], 'big'), h[9])
            else:
                g, c, nxt, ix = (int.from_bytes(h[0:2], 'big'), int.from_bytes(h[2:4], 'big'),
                                 int.from_bytes(h[4:7], 'big'), h[7])
            if g != group or c != chunk or ix != index:
                raise ValueError('index %d group %d chunk %d: sector %d belongs to index %d group %d chunk %d'
                                 % (index, group, chunk, sector, ix, g, c))
            take = min(size - len(out), SECTOR - head)
            out += self.dat[at + head:at + head + take]
            sector = nxt
            chunk += 1
        return bytes(out)


def container_len(c):
    """How much of a container its CRC covers: everything but a trailing two-byte version."""
    clen = int.from_bytes(c[1:5], 'big')
    return 5 + clen + (4 if c[0] else 0)


def decompress(c):
    comp, clen = c[0], int.from_bytes(c[1:5], 'big')
    if comp == 0:
        return c[5:5 + clen]
    dlen = int.from_bytes(c[5:9], 'big')
    payload = c[9:9 + clen]
    if comp == 1:
        d = bz2.decompress(b'BZh1' + payload)
    elif comp == 2:
        d = gzip.decompress(payload)
    else:
        raise ValueError('compression %d is not handled here' % comp)
    if len(d) != dlen:
        raise ValueError('decompressed to %d bytes, the header says %d' % (len(d), dlen))
    return d


class Buf:
    def __init__(self, b):
        self.b, self.p = b, 0

    def u8(self):
        self.p += 1
        return self.b[self.p - 1]

    def u16(self):
        self.p += 2
        return int.from_bytes(self.b[self.p - 2:self.p], 'big')

    def u32(self):
        self.p += 4
        return int.from_bytes(self.b[self.p - 4:self.p], 'big')

    def big_smart(self):
        if self.b[self.p] & 0x80:
            return self.u32() & 0x7FFFFFFF
        return self.u16()


def reference(table):
    """An index's reference table: its header and, per group, (id, namehash, crc, revision, files)."""
    b = Buf(decompress(table))
    protocol = b.u8()
    if not 5 <= protocol <= 7:
        raise ValueError('reference table protocol %d' % protocol)
    revision = b.u32() if protocol >= 6 else 0
    flags = b.u8()
    named, sized = bool(flags & 1), bool(flags & 4)
    num = b.big_smart if protocol >= 7 else b.u16
    n = num()
    ids, last = [], 0
    for _ in range(n):
        last += num()
        ids.append(last)
    names = [b.u32() for _ in range(n)] if named else [0] * n
    crcs = [b.u32() for _ in range(n)]
    if flags & 2:
        b.p += 64 * n
    if sized:
        b.p += 8 * n
    revs = [b.u32() for _ in range(n)]
    counts = [num() for _ in range(n)]
    files = []
    for k in range(n):
        fids, last = [], 0
        for _ in range(counts[k]):
            last += num()
            fids.append(last)
        files.append(fids)
    fnames = [[b.u32() for _ in f] if named else [0] * len(f) for f in files]
    groups = [(ids[k], names[k], crcs[k], revs[k], list(zip(files[k], fnames[k]))) for k in range(n)]
    return protocol, revision, named, groups


def convert(disk, index, out_dir):
    table = disk.read(255, index)
    if table is None:
        return None
    protocol, revision, named, groups = reference(table)
    missing = 0
    path = os.path.join(out_dir, '%d.flatcache' % index)
    with open(path + '.part', 'w', encoding='ascii', newline='\n') as f:
        f.write('protocol=%d\nrevision=%d\ncompression=%d\ncrc=%d\nnamed=%s\n'
                % (protocol, revision, table[0], zlib.crc32(table[:container_len(table)]),
                   'true' if named else 'false'))
        for gid, namehash, crc, rev, files in groups:
            f.write('id=%d\nnamehash=%d\nrevision=%d\ncrc=%d\n' % (gid, namehash, rev, crc))
            c = disk.read(index, gid)
            if c is None:
                missing += 1
            else:
                got = zlib.crc32(c[:container_len(c)])
                if got != crc:
                    raise ValueError('index %d group %d: CRC %d, the reference table says %d'
                                     % (index, gid, got, crc))
                f.write('contents=%s\ncompression=%d\n' % (base64.b64encode(c).decode('ascii'), c[0]))
            for fid, fh in files:
                f.write('file=%d=%d\n' % (fid, fh))
    os.replace(path + '.part', path)
    return len(groups), missing


def main():
    ap = argparse.ArgumentParser(description=__doc__.split('\n')[0])
    ap.add_argument('disk', help='folder with main_file_cache.dat2 and its idx files')
    ap.add_argument('out', help='folder to write N.flatcache into')
    ap.add_argument('--indexes', help='comma-separated indexes to write (default: all of them)')
    a = ap.parse_args()
    disk = Disk(a.disk)
    wanted = [int(x) for x in a.indexes.split(',')] if a.indexes else disk.indexes()
    os.makedirs(a.out, exist_ok=True)
    for index in wanted:
        try:
            r = convert(disk, index, a.out)
        except (ValueError, OSError, EOFError) as e:
            print('disk2flat: index %d: %s' % (index, e), file=sys.stderr)
            return 1
        if r is None:
            print('disk2flat: index %d has no reference table' % index, file=sys.stderr)
            return 1
        n, missing = r
        print('index %3d  %6d groups' % (index, n))
        if missing:
            # A complete cache has every group its reference tables list; a gap is a short or
            # damaged download, and a reader would only find out at the group it needed.
            print('disk2flat: index %d: %d of its %d groups are not on disk' % (index, missing, n),
                  file=sys.stderr)
            return 1
    return 0


if __name__ == '__main__':
    sys.exit(main())
