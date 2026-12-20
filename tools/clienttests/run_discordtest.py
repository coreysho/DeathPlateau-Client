#!/usr/bin/env python3
"""Headless test for the Discord status plugin.

DiscordTest checks the frames, the words, the places and the plugin against an in-memory Discord.
Then this script stands a pretend Discord up on the operating system's own pipe - a Windows named
pipe, or a Unix socket elsewhere - and has the plugin's real pipe code connect to it, handshake,
set a status and clear it, so the part that only a real computer can run runs too. The areas are
checked against the npcs the content spawns in them when the content is beside this repository
(DP_CONTENT).

    python3 tools/clienttests/run_discordtest.py
"""
import json
import os
import shutil
import socket
import struct
import subprocess
import sys
import tempfile
import threading

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SRC = os.path.join(ROOT, 'src/main/java')
LAUNCHER_SRC = os.path.join(ROOT, 'launcher/src')
TESTS = [os.path.join(HERE, 'DiscordTest.java')]
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
TEST_CLASS = 'jagex2.client.plugin.builtin.DiscordTest'


class PretendDiscord:
    """Answers a handshake with READY and each command with an echo, and keeps what it was sent."""

    def __init__(self):
        self.frames = []
        self.error = None

    def serve(self, read, write):
        try:
            while True:
                head = read(8)
                if len(head) < 8:
                    return
                op, length = struct.unpack('<ii', head)
                body = read(length).decode('utf-8')
                self.frames.append((op, json.loads(body)))
                if op == 0:
                    reply = {'cmd': 'DISPATCH', 'evt': 'READY', 'data': {'v': 1}}
                else:
                    reply = {'cmd': 'SET_ACTIVITY', 'evt': None, 'data': {}}
                out = json.dumps(reply).encode('utf-8')
                write(struct.pack('<ii', 1, len(out)) + out)
        except Exception as e:  # noqa: BLE001 - reported by the checks below, not raised on a thread
            self.error = repr(e)


def windows_pipe(name, discord, ready):
    """A named pipe served through the Windows API, as the Discord app opens its own."""
    import ctypes
    from ctypes import wintypes
    k32 = ctypes.WinDLL('kernel32', use_last_error=True)
    k32.CreateNamedPipeW.restype = wintypes.HANDLE
    k32.CreateNamedPipeW.argtypes = [wintypes.LPCWSTR, wintypes.DWORD, wintypes.DWORD, wintypes.DWORD,
                                     wintypes.DWORD, wintypes.DWORD, wintypes.DWORD, wintypes.LPVOID]
    k32.ConnectNamedPipe.argtypes = [wintypes.HANDLE, wintypes.LPVOID]
    k32.ReadFile.argtypes = [wintypes.HANDLE, wintypes.LPVOID, wintypes.DWORD, ctypes.POINTER(wintypes.DWORD), wintypes.LPVOID]
    k32.WriteFile.argtypes = [wintypes.HANDLE, wintypes.LPCVOID, wintypes.DWORD, ctypes.POINTER(wintypes.DWORD), wintypes.LPVOID]
    k32.CloseHandle.argtypes = [wintypes.HANDLE]
    handle = k32.CreateNamedPipeW(name, 3, 0, 1, 65536, 65536, 0, None)  # duplex, byte mode, one instance
    if handle in (None, wintypes.HANDLE(-1).value):
        discord.error = 'CreateNamedPipe failed: %d' % ctypes.get_last_error()
        ready.set()
        return
    ready.set()
    try:
        k32.ConnectNamedPipe(handle, None)

        def read(n):
            out = b''
            while len(out) < n:
                buf = ctypes.create_string_buffer(n - len(out))
                got = wintypes.DWORD(0)
                if not k32.ReadFile(handle, buf, n - len(out), ctypes.byref(got), None) or got.value == 0:
                    return out
                out += buf.raw[:got.value]
            return out

        def write(data):
            done = wintypes.DWORD(0)
            k32.WriteFile(handle, data, len(data), ctypes.byref(done), None)

        discord.serve(read, write)
    finally:
        k32.CloseHandle(handle)


def unix_socket(path, discord, ready):
    server = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM)
    server.bind(path)
    server.listen(1)
    server.settimeout(30)
    ready.set()
    try:
        conn, _ = server.accept()
    except OSError as e:
        discord.error = repr(e)
        server.close()
        return

    def read(n):
        out = b''
        while len(out) < n:
            chunk = conn.recv(n - len(out))
            if not chunk:
                return out
            out += chunk
        return out

    discord.serve(read, conn.sendall)
    conn.close()
    server.close()


def real_pipe(java, classes, work):
    """The plugin's own pipe code against a pretend Discord on a real pipe. 0 passed, 1 failed, 2 skipped."""
    discord = PretendDiscord()
    ready = threading.Event()
    if os.name == 'nt':
        kind = 'pipe'
        path = r'\\.\pipe\dp-discord-test-%d' % os.getpid()
        server = threading.Thread(target=windows_pipe, args=(path, discord, ready), daemon=True)
    elif hasattr(socket, 'AF_UNIX'):
        kind = 'socket'
        path = os.path.join(work, 'discord-ipc-0')
        server = threading.Thread(target=unix_socket, args=(path, discord, ready), daemon=True)
    else:
        print('  SKIP  no local pipes on this system')
        return 2
    server.start()
    ready.wait(10)
    r = subprocess.run([java, '-Dfile.encoding=UTF-8', '-cp', classes, TEST_CLASS, kind, path],
                       capture_output=True, text=True, cwd=work, timeout=60)
    out = r.stdout
    if kind == 'socket' and 'cannot open a local socket' in out:
        print('  SKIP  this Java is older than 16 and has no Unix sockets - the plugin does nothing here, by design')
        return 2
    for line in out.split('\n'):
        if line.strip():
            print(line)
    server.join(10)
    fails = 0 if r.returncode == 0 else 1

    def check(ok, what):
        nonlocal fails
        print(('  ok   ' if ok else 'FAIL   ') + what)
        if not ok:
            fails += 1

    ops = [op for op, _ in discord.frames]
    check(discord.error is None, 'the pretend Discord saw nothing malformed (%s)' % discord.error)
    check(ops == [0, 1, 1], 'it was sent a handshake and two commands: %s' % ops)
    if ops == [0, 1, 1]:
        hello, shown, cleared = (body for _, body in discord.frames)
        check(hello == {'v': 1, 'client_id': '1583998815768420354'}, 'the handshake names the Death Plateau application: %s' % hello)
        activity = shown['args']['activity']
        check(shown['cmd'] == 'SET_ACTIVITY' and activity['details'] == 'Training Woodcutting'
              and activity['state'] == 'In Varrock' and activity['buttons'][0]['label'] == 'Play Death Plateau',
              'the status arrived whole and parses as JSON: %s' % activity)
        check(isinstance(shown['args']['pid'], int) and shown['args']['pid'] > 0, 'with this process id, so Discord clears it when the game goes')
        check(cleared['args']['activity'] is None, 'and the second command cleared it')
    return 0 if fails == 0 else 1


def main():
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_discordtest: needs javac and java on PATH')
    work = tempfile.mkdtemp(prefix='discordtest')
    try:
        sources = []
        for where in (SRC, LAUNCHER_SRC):
            for root, _dirs, files in os.walk(where):
                sources += [os.path.join(root, f) for f in files if f.endswith('.java')]
        classes = os.path.join(work, 'classes')
        os.makedirs(classes)
        listing = os.path.join(work, 'sources.txt')
        with open(listing, 'w', encoding='utf-8') as out:
            out.write('\n'.join('"%s"' % s.replace('\\', '/') for s in sources))
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes, '@' + listing],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit('run_discordtest: the client does not compile')
        print('client compiles: %d sources' % len(sources))
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes, '-d', classes] + TESTS,
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_discordtest: the test does not compile')

        r = subprocess.run([java, '-Dfile.encoding=UTF-8', '-Ddp.content=' + CONTENT, '-cp', classes, TEST_CLASS],
                           capture_output=True, text=True, cwd=work, timeout=300)
        lines = [l for l in r.stdout.split('\n') if l.strip()]
        for l in lines:
            print(l)
        if r.returncode != 0 and not any(l.startswith('FAIL') for l in lines):
            print(r.stderr[-4000:])
        suite = 0 if r.returncode == 0 else 1

        print()
        print('6. a real pipe')
        pipe = real_pipe(java, classes, work)
        return 1 if suite or pipe == 1 else 0
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
