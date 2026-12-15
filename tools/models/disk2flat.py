#!/usr/bin/env python3
"""Turns an Old School disk cache into the flat layout the orbs tools read (caches/osrs-2746).

    python3 tools/models/disk2flat.py [--allow-missing] DISK_DIR OUT_DIR

DISK_DIR holds main_file_cache.dat2 and its .idx files - what OpenRS2's disk.zip unpacks to, or a
game client's own cache folder. OUT_DIR gets one N.flatcache text file per index:

    protocol=7                    the index's reference table: format, version, whether named
    revision=...
    named=true
    id=G                          then, for each group in it:
    namehash=H                      (named indexes only)
    revision=R
    crc=C
    contents=BASE64                 the group's container exactly as the disk holds it - still
                                    compressed, so a reader decompresses it itself
    file=F=H                        one line per file in the group, with its name hash

A GROUP MISSING FROM THE DISK STOPS IT. The reference table lists every group the cache should
hold; one that is not on disk would leave a hole the orbs checks then report as a wrong sprite or a
font that is not there, far from the cause. OpenRS2's archive caches are whole, so the nightly
treats a hole as a bad download. A game client's own cache fills in as it plays and is often
partial: pass --allow-missing to convert what it holds and list the holes instead.

NAME HASHES ARE WRITTEN UNSIGNED. The readers (orbs_reference.read_flat_named) hash a name into an
unsigned 32-bit value and compare it to this line as it stands, and font p11_full's hash is above
2^31 - so a signed hash here would make the font impossible to find.

WHO NEEDS IT. The nightly's orbs job: mutate_orbs, run_orbstest and orbs_cachefacts hold the status
orbs against OpenRS2's cache 2746 (Old School build 241). The nightly downloads that cache's
disk.zip, checks its sha256 and runs this; see .github/workflows/mutations-nightly.yaml.
"""
import argparse
import base64
import bz2
import gzip
import os
import struct
import sys
import zlib

SECTOR = 520


class Disk:
    def __init__(self, folder):
        self.folder = folder
        self.dat = open(os.path.join(folder, 'main_file_cache.dat2'), 'rb')

    def indexes(self):
        out = []
        for name in os.listdir(self.folder):
            if name.startswith('main_file_cache.idx'):
                n = int(name[len('main_file_cache.idx'):])
                if n != 255:
                    out.append(n)
        return sorted(out)

    def read(self, index, group):
        """One group's container, as stored. None if the index does not hold it."""
        path = os.path.join(self.folder, 'main_file_cache.idx%d' % index)
        with open(path, 'rb') as fh:
            fh.seek(group * 6)
            entry = fh.read(6)
        if len(entry) < 6:
            return None
        size = int.from_bytes(entry[0:3], 'big')
        sector = int.from_bytes(entry[3:6], 'big')
        if size == 0 or sector == 0:
            return None
        big = group > 0xFFFF
        head = 10 if big else 8
        out = bytearray()
        chunk = 0
        while len(out) < size:
            if sector == 0:
                sys.exit('index %d group %d: the sector chain ends %d bytes short' % (index, group, size - len(out)))
            self.dat.seek(sector * SECTOR)
            block = self.dat.read(SECTOR)
            if big:
                g, c, nxt, idx = struct.unpack('>iH', block[0:6]) + (int.from_bytes(block[6:9], 'big'), block[9])
            else:
                g, c, nxt, idx = struct.unpack('>HH', block[0:4]) + (int.from_bytes(block[4:7], 'big'), block[7])
            if g != group or c != chunk or idx != index:
                sys.exit('index %d group %d: sector %d belongs to index %d group %d chunk %d (wanted chunk %d)'
                         % (index, group, sector, idx, g, c, chunk))
            take = min(size - len(out), SECTOR - head)
            out += block[head:head + take]
            sector = nxt
            chunk += 1
        return bytes(out)


def decompress(c):
    kind, clen = c[0], int.from_bytes(c[1:5], 'big')
    if kind == 0:
        return c[5:5 + clen]
    dlen = int.from_bytes(c[5:9], 'big')
    payload = c[9:9 + clen]
    if kind == 1:
        d = bz2.decompress(b'BZh1' + payload)
    elif kind == 2:
        d = gzip.decompress(payload)
    else:
        sys.exit('compression %d is not handled here' % kind)
    if len(d) != dlen:
        sys.exit('a container decompressed to %d bytes, not the %d it says' % (len(d), dlen))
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

    def smart32(self):
        return self.u32() & 0x7FFFFFFF if self.b[self.p] & 0x80 else self.u16()

    def skip(self, n):
        self.p += n


def reference_table(data):
    """A JS5 reference table: (protocol, revision, named, [group dicts])."""
    b = Buf(data)
    protocol = b.u8()
    if protocol < 5 or protocol > 7:
        sys.exit('reference table protocol %d is not one this reads' % protocol)
    revision = b.u32() if protocol >= 6 else 0
    flags = b.u8()
    named, digests, lengths, ucrc = flags & 1, flags & 2, flags & 4, flags & 8
    count = b.smart32 if protocol >= 7 else b.u16
    n = count()
    ids, last = [], 0
    for _ in range(n):
        last += count()
        ids.append(last)
    groups = [{'id': g} for g in ids]
    if named:
        for g in groups:
            g['namehash'] = b.u32()
    for g in groups:
        g['crc'] = b.u32()
    if ucrc:
        b.skip(4 * n)
    if digests:
        b.skip(64 * n)
    if lengths:
        b.skip(8 * n)
    for g in groups:
        g['revision'] = b.u32()
    for g in groups:
        g['nfiles'] = count()
    for g in groups:
        fids, last = [], 0
        for _ in range(g['nfiles']):
            last += count()
            fids.append(last)
        g['files'] = fids
    for g in groups:
        g['filehashes'] = [b.u32() for _ in g['files']] if named else [None] * len(g['files'])
    return protocol, revision, bool(named), groups


def write_index(disk, index, out, allow_missing=False):
    table = disk.read(255, index)
    if table is None:
        return None
    protocol, revision, named, groups = reference_table(decompress(table))
    path = os.path.join(out, '%d.flatcache' % index)
    missing = bad = 0
    with open(path + '.tmp', 'w', newline='\n') as fh:
        fh.write('protocol=%d\nrevision=%d\nnamed=%s\n' % (protocol, revision, 'true' if named else 'false'))
        for g in groups:
            c = disk.read(index, g['id'])
            if c is None:
                missing += 1
                continue
            # The crc covers the container without the two-byte version some carry at the end.
            clen = int.from_bytes(c[1:5], 'big') + (5 if c[0] == 0 else 9)
            if zlib.crc32(c[:clen]) & 0xFFFFFFFF != g['crc']:
                bad += 1
            fh.write('id=%d\n' % g['id'])
            if named:
                fh.write('namehash=%d\n' % g['namehash'])
            fh.write('revision=%d\ncrc=%d\n' % (g['revision'], g['crc']))
            fh.write('contents=%s\n' % base64.b64encode(c).decode('ascii'))
            for f, h in zip(g['files'], g['filehashes']):
                fh.write('file=%d=%d\n' % (f, h if h is not None else 0))
    if bad:
        os.remove(path + '.tmp')
        sys.exit('index %d: %d groups do not match their reference table crc - a damaged cache' % (index, bad))
    if missing and not allow_missing:
        os.remove(path + '.tmp')
        sys.exit('index %d: %d of its %d groups are not on disk - an incomplete cache'
                 ' (--allow-missing converts it anyway)' % (index, missing, len(groups)))
    os.replace(path + '.tmp', path)
    return len(groups), missing


def main():
    ap = argparse.ArgumentParser(description=__doc__.split('\n')[0])
    ap.add_argument('disk', help='a folder holding main_file_cache.dat2 and its .idx files')
    ap.add_argument('out', help='the flat cache folder to write (caches/osrs-2746)')
    ap.add_argument('--allow-missing', action='store_true',
                    help='convert a cache with groups missing from disk, listing them, instead of stopping')
    a = ap.parse_args()
    disk = Disk(a.disk)
    os.makedirs(a.out, exist_ok=True)
    for index in disk.indexes():
        r = write_index(disk, index, a.out, a.allow_missing)
        if r is None:
            print('index %3d  no reference table, skipped' % index)
            continue
        print('index %3d  %6d groups%s' % (index, r[0], ('  (%d not on disk)' % r[1]) if r[1] else ''))


if __name__ == '__main__':
    main()
