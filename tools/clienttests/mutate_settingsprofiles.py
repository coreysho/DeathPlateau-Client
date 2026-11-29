#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_settingsprofilestest.py (DeathPlateau-Bugs#129).

    python3 tools/clienttests/mutate_settingsprofiles.py [filter]
"""
import os
import subprocess
import sys

# THE WORKING TREE IS NEVER WRITTEN - see mutate_guard.workspace.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
JAVA = os.path.join(ROOT, 'src/main/java/jagex2/client')
PROFILES = os.path.join(JAVA, 'SettingsProfiles.java')
CONFIG = os.path.join(JAVA, 'plugin/PluginConfig.java')
STORE = os.path.join(JAVA, 'plugin/PluginStore.java')
MANAGER = os.path.join(JAVA, 'plugin/PluginManager.java')
DISPLAY = os.path.join(JAVA, 'DisplaySettings.java')
CLIENT = os.path.join(JAVA, 'Client.java')
RUNNER = os.path.join(HERE, 'run_settingsprofilestest.py')

# What both accepted-login paths have between `this.ingame = true;` and the hook, read from
# Client.java rather than copied here, so a reworded comment above the hook does not stale it.
def _after_ingame():
    with open(CLIENT, encoding='utf-8') as f:
        text = f.read()
    start = text.find('\t\t\t\tDevLog.log("SESSION", "logged in as \\"" + arg0 + "\\"");\n')
    end = text.find(HOOK_CALL, start)
    return text[start:end] if start >= 0 and end > start else '<the login hook is not where it was>'


HOOK_CALL = '\t\t\t\t\tthis.plugins.onLoginAccepted(arg0);\n'
AFTER_INGAME = _after_ingame()

MUTS = [
    # THE NO-MIGRATION PROMISE: Default is the files players already have.
    (PROFILES, 'Default moved into the profiles folder, so every player loses their settings',
     '\t\tif (DEFAULT_ID.equals(id)) {\n\t\t\treturn legacy(name);\n\t\t}\n', ''),
    (PROFILES, 'a copy of a profile starting empty',
     '\t\t\t\tcopy(fileIn(copyOf, FILES[i]), new File(dir, FILES[i]));', '\t\t\t\t// not copied'),
    (PROFILES, 'the profile in use forgotten at the next start',
     '\t\t\tp.setProperty("last", active);', '\t\t\tp.setProperty("last", DEFAULT_ID);'),
    (PROFILES, 'account names linked as typed, so "lord_fooby" misses "Lord Fooby"',
     '\t\treturn JString.fromBase37(encoded);', '\t\treturn account.trim();'),
    (PROFILES, 'the profile in use deletable',
     '\t\tif (p == null || DEFAULT_ID.equals(id) || id.equals(active)) {',
     '\t\tif (p == null || DEFAULT_ID.equals(id)) {'),
    (PROFILES, 'a deleted profile leaving its links behind',
     '\t\t\tif (it.next().getValue().equals(id)) {\n\t\t\t\tit.remove();\n\t\t\t}',
     '\t\t\tit.next();'),
    # A SWITCH CARRYING THE OLD PROFILE'S VALUES ACROSS.
    (CONFIG, 'a setting the new profile never saved keeping the old profile\'s value',
     '\t\t\t\t\titem.field.set(item.target, item.declaredDefault);', '\t\t\t\t\t// kept'),
    (STORE, 'the plugin store keeping the old file\'s values when it is re-pointed',
     '\t\tthis.values.clear();\n\t\tthis.file = file;', '\t\tthis.file = file;'),
    (DISPLAY, 'Display keeping the old profile\'s game scale',
     '\t\tgameScale = 100;\n\t\tsmoothScale = false;', '\t\tsmoothScale = false;'),
    (MANAGER, 'the switch not re-reading the DP settings',
     '\t\tjagex2.client.QolSettings.load();', ''),
    (MANAGER, 'the switch not re-reading any plugin\'s settings',
     '\t\t\tthis.entries.get(i).config.reload();', ''),
    (MANAGER, 'the switch leaving on a plugin the new profile has off',
     '\t\t\tif (entry.enabled && !want[i]) {\n\t\t\t\tthis.stop(entry);',
     '\t\t\tif (false) {\n\t\t\t\tthis.stop(entry);'),
    (MANAGER, 'the switch not starting a plugin the new profile has on',
     '\t\t\tif (!entry.enabled && want[i]) {\n\t\t\t\tthis.start(entry);',
     '\t\t\tif (false) {\n\t\t\t\tthis.start(entry);'),
    (MANAGER, 'a linked login switching silently',
     '\t\t\tpublic void run() {\n\t\t\t\tPluginManager.this.ctx.addChatMessage(line);',
     '\t\t\tpublic void run() {'),
    # THE CLIENT'S HALF: the hook has to be called, on a login (var8 == 2) and on a reconnect
    # (var8 == 15). The two blocks are word for word the same, so each is found by what comes
    # before it.
    (CLIENT, 'a login never telling the manager who logged in',
     '\t\t\t\tthis.field571 = true;\n\t\t\t\tthis.ingame = true;\n' + AFTER_INGAME + HOOK_CALL,
     '\t\t\t\tthis.field571 = true;\n\t\t\t\tthis.ingame = true;\n' + AFTER_INGAME + '\t\t\t\t\t// no hook\n'),
    (CLIENT, 'a reconnect never telling the manager who logged in',
     '} else if (var8 == 15) {\n\t\t\t\tthis.ingame = true;\n' + AFTER_INGAME + HOOK_CALL,
     '} else if (var8 == 15) {\n\t\t\t\tthis.ingame = true;\n' + AFTER_INGAME + '\t\t\t\t\t// no hook\n'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    paths = sorted(set(m[0] for m in MUTS))
    orig = dict((p, read_source(p)) for p in paths)
    _work, inside = workspace('settingsprofiles')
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
