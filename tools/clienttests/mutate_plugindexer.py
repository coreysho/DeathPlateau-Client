#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_plugindexertest.py (the hub's plugin converter for
phones, android/buildSrc's PluginDexer, Relocation and Linkage).

Each mutation breaks one thing the converter promises - a refusal, the shim move, the manifest
the phone's loader reads, the fixed bytes - and the suite has to go red for it.

    python3 tools/clienttests/mutate_plugindexer.py [filter]

Skipped (exit 2) where the suite is: no Android SDK.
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
T = os.path.join(ROOT, 'android/buildSrc/src/main/java/deathplateau/tooling')
DEXER = os.path.join(T, 'PluginDexer.java')
LINKAGE = os.path.join(T, 'Linkage.java')
RELOCATION = os.path.join(T, 'Relocation.java')
RUNNER = os.path.join(HERE, 'run_plugindexertest.py')

MUTS = [
    (DEXER, 'the classes are not moved onto the shim',
     '\t\t\tmoved.put(e.getKey(), Relocation.relocate(e.getValue()));',
     '\t\t\tmoved.put(e.getKey(), e.getValue());'),
    (RELOCATION, 'Swing is not moved, so a Swing plugin is refused for the wrong name',
     '\t\t"javax/swing/",\n', ''),
    (DEXER, 'no link check at all: whatever compiles is shipped to phones',
     '\t\tif (!findings.resolves() || !findings.desktopRefs.isEmpty()) {',
     '\t\tif (false) {'),
    (DEXER, 'desktop-only parts of the client let through',
     '\t\tif (!findings.resolves() || !findings.desktopRefs.isEmpty()) {',
     '\t\tif (!findings.resolves()) {'),
    (LINKAGE, 'a class no phone has is not reported',
     '\t\t\t\tmissingClasses.computeIfAbsent(name, k -> new TreeSet<>()).add(outer);\n', ''),
    (LINKAGE, 'a method no phone has is not reported',
     '\t\t\t\t\tmissingMembers.computeIfAbsent(owner + "." + name + (method ? "" : ":") + desc, k -> new TreeSet<>()).add(outer);\n',
     ''),
    (DEXER, 'a plugin may bring a class the phone already has',
     '\t\t\tif (world.has(internal)) {', '\t\t\tif (false) {'),
    (DEXER, 'a manifest naming a class the jar lacks is not caught',
     '\t\t\tif (internal.length() > 0 && !moved.containsKey(internal + ".class")) {',
     '\t\t\tif (false) {'),
    (DEXER, 'a jar with no manifest gets no Plugin-Class, so a phone loads nothing from it',
     '\t\t\tpluginClasses = String.join(",", top);', '\t\t\tpluginClasses = "";'),
    (DEXER, 'inner classes named as plugins when the jar does not say',
     "\t\t\t\tif (name.indexOf('$') < 0) {", '\t\t\t\tif (true) {'),
    (DEXER, 'the manifest says the wrong desktop jar',
     '+ CONVERTED_FROM + ": " + hex(sha256(whole))', '+ CONVERTED_FROM + ": " + hex(sha256(new byte[0]))'),
    (DEXER, "the plugin's own files left behind",
     '\t\tentries.putAll(resources);\n', ''),
    (DEXER, 'entries stamped with the time of the build, so no two builds match',
     '\t\te.setTimeLocal(EPOCH);\n', ''),
    (DEXER, 'the class files shipped beside the dex',
     '\t\tentries.putAll(resources);\n', '\t\tentries.putAll(resources);\n\t\tentries.putAll(moved);\n'),
    (DEXER, 'a jar with no classes passes',
     '\t\tif (classes.isEmpty()) {', '\t\tif (false) {'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    paths = sorted(set(m[0] for m in MUTS))
    orig = dict((p, read_source(p)) for p in paths)
    work, inside = workspace('plugindexer')
    # android/ is not in the shared copy (its build directory is large), so the converter's
    # sources are copied in here; the packed jar is the real tree's, which only supplies the
    # phone's classes and ASM - the suite compiles the converter from the copy's source.
    shutil.copytree(os.path.join(ROOT, 'android/buildSrc/src'), os.path.join(work, 'android/buildSrc/src'))
    props = os.path.join(ROOT, 'android/local.properties')
    if os.path.isfile(props):
        shutil.copy(props, os.path.join(work, 'android/local.properties'))
    env = dict(os.environ)
    if not env.get('DP_PLUGIN_DEXER'):
        r = subprocess.run([os.path.join(ROOT, 'gradlew'), '-p', 'android', 'pluginDexer', '-q'],
                           cwd=ROOT, capture_output=True, text=True)
        jar = os.path.join(ROOT, 'android/build/dexer/plugin-dexer.jar')
        if r.returncode != 0 or not os.path.isfile(jar):
            print('SKIP: could not build plugin-dexer.jar (no Android SDK?)')
            return 2
        env['DP_PLUGIN_DEXER'] = jar

    base = subprocess.run([sys.executable, inside(RUNNER)], capture_output=True, text=True, env=env)
    if base.returncode == 2:
        print('SKIP: the suite skips here (no Android SDK)')
        return 2
    if base.returncode != 0:
        print(base.stdout[-3000:])
        print('the suite fails before any mutation - fix that first')
        return 1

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
            r = subprocess.run([sys.executable, inside(RUNNER)], capture_output=True, text=True, env=env)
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
            print('  %-5s %-80s %s' % ('red?', why, 'failed without naming a check: '
                                       + (r.stdout + r.stderr).strip().split('\n')[-1][:60]))
            loose += 1
    print()
    print('%d of %d caught' % (len(muts) - bad - loose, len(muts)))
    return 0 if bad == 0 and loose == 0 else 1


if __name__ == '__main__':
    sys.exit(main())
