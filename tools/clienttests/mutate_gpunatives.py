#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_gpunativestest.py (DeathPlateau-Bugs#137).

    python3 tools/clienttests/mutate_gpunatives.py [filter]
"""
import os
import shutil
import subprocess
import sys

# THE WORKING TREE IS NEVER WRITTEN - see mutate_guard.workspace.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
GRADLE = os.path.join(ROOT, 'build.gradle')
NATIVES = os.path.join(ROOT, 'src/gpu/java/jagex2/client/plugin/builtin/GpuNatives.java')
PLUGIN = os.path.join(ROOT, 'src/gpu/java/jagex2/client/plugin/builtin/GpuPlugin.java')
RUNNER = os.path.join(HERE, 'run_gpunativestest.py')

MUTS = [
    # THE BUILD: the set a 32-bit Java needs, dropped again (the release-309 jar).
    (GRADLE, 'the 32-bit Windows natives not bundled',
     "'natives-windows-x86', ", ''),
    (GRADLE, 'the ARM Windows natives not bundled',
     "'natives-windows-arm64',\n", '\n'),
    # GPUNATIVES: where it looks, and what it tells the player.
    (NATIVES, 'looking in the wrong folder for Windows',
     'return "windows/" + arch + "/org/lwjgl/lwjgl.dll";', 'return "windows/x64/org/lwjgl/lwjgl.dll";'),
    (NATIVES, 'the Mac library under its Linux name',
     'return "macos/" + arch + "/org/lwjgl/liblwjgl.dylib";', 'return "macos/" + arch + "/org/lwjgl/liblwjgl.so";'),
    (NATIVES, 'a missing library not recognised as LWJGL\'s',
     'if (t instanceof UnsatisfiedLinkError || m.contains("Failed to locate library")',
     'if (false'),
    (NATIVES, 'every OpenGL failure taken for LWJGL\'s library',
     '\t\treturn false;\n\t}\n', '\t\treturn true;\n\t}\n'),
    (NATIVES, 'always blaming antivirus, even with no library for this Java',
     'if (!inJar) {', 'if (false) {'),
    # THE PLUGIN: asks for the words, before the retry.
    (PLUGIN, 'the plugin never asking why',
     'if (GpuNatives.isNativeLoadFailure(first)) {', 'if (false) {'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    paths = sorted(set(m[0] for m in MUTS))
    orig = dict((p, read_source(p)) for p in paths)
    _work, inside = workspace('gpunatives')
    # build.gradle is not part of the workspace copy; the runner reads it, so it goes in.
    shutil.copyfile(GRADLE, inside(GRADLE))
    muts = [m for m in MUTS if not only or only in m[1]]
    print('running %d of %d mutations' % (len(muts), len(MUTS)))
    bad = loose = 0
    for path, why, find, repl in muts:
        n = orig[path].count(find)
        if n != 1:
            print('  SKIP (pattern %s) %s'
                  % ('not found' if n == 0 else 'matches %d times' % n, why))
            bad += 1
            continue
        try:
            with open(inside(path), 'w', encoding='utf-8', newline='') as f:
                f.write(orig[path].replace(find, repl))
            r = subprocess.run([sys.executable, inside(RUNNER)], capture_output=True, text=True)
        finally:
            with open(inside(path), 'w', encoding='utf-8', newline='') as f:
                f.write(orig[path])
        fired = [l.strip()[5:].strip() for l in r.stdout.split('\n') if l.startswith('FAIL')]
        if r.returncode == 0:
            print('  %-5s %-80s %s' % ('GREEN', why, 'NOT CAUGHT'))
            bad += 1
        elif fired:
            print('  %-5s %-80s %s' % ('red', why, 'caught by: ' + fired[0][:52]))
        else:
            print('  %-5s %-80s %s' % ('red', why,
                  'caught, but by a non-zero exit with no check named - a crash is not a catch'))
            loose += 1
    print()
    if bad:
        print('%d MUTATIONS SURVIVED OR SKIPPED' % bad)
    elif loose:
        print('every mutation was caught, but %d only by a crash' % loose)
    else:
        print('every mutation was caught, each by a named check')
    return 1 if bad or loose else 0


if __name__ == '__main__':
    sys.exit(main())
