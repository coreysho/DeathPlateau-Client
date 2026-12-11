#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_settingssynctest.py: cloud sync of the settings profiles.

    python3 tools/clienttests/mutate_settingssync.py [filter]

Each mutation is one way the sync could be wrong that nothing on a single computer would show -
it only shows on the other computer, days later. Every one must be caught by a named check.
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
SYNC = os.path.join(JAVA, 'SettingsSync.java')
PROFILES = os.path.join(JAVA, 'SettingsProfiles.java')
CLIENT = os.path.join(JAVA, 'Client.java')
PANEL = os.path.join(JAVA, 'plugin/ui/ProfilesPanel.java')
HUB = os.path.join(JAVA, 'plugin/hub/Hub.java')
SIDEBAR = os.path.join(JAVA, 'plugin/ui/Sidebar.java')
RUNNER = os.path.join(HERE, 'run_settingssynctest.py')

MUTS = [
    # A NEW COMPUTER'S DEFAULTS ARE NEWER THAN THE PLAYER'S SETTINGS.
    (SYNC, "a new computer's first sync sending its fresh defaults, which then win",
     '\t\t\t\t\tif (there == null) {\n\t\t\t\t\t\tsend.put(', '\t\t\t\t\tif (true) {\n\t\t\t\t\t\tsend.put('),
    (SYNC, "a profile with the same folder id as a different one in the cloud merged into it",
     '\t\t\tif (there != null && there.v != null && !there.v.equalsIgnoreCase(p.name)) {',
     '\t\t\tif (false) {'),
    (PROFILES, 'a reassigned profile losing its files',
     '\t\tif (from.isDirectory() && !from.renameTo(new File(root(), fresh))) {',
     '\t\tif (false) {'),
    # THE PLAYER'S OWN CHANGES.
    (SYNC, 'a setting changed while a sync was in the air overwritten by it',
     '\t\t\tif (!same(here, before.get(name)) || !validName(name)) {', '\t\t\tif (!validName(name)) {'),
    (SYNC, 'every change stamped with the time of the sync, not of the change',
     '\t\tlong at = fileOf(unit).lastModified();', '\t\tlong at = 0L;'),
    (SYNC, "the computer's clock not sent, so a wrong one wins every argument",
     '\t\ts.append("{\\"clock\\":").append(System.currentTimeMillis())', '\t\ts.append("{\\"clock\\":").append(0L)'),
    (SYNC, 'a deletion never sent, so a deleted profile comes back',
     '\t\t\tif (!local.containsKey(known.getKey()) && !GONE.equals(known.getValue())) {', '\t\t\tif (false) {'),
    (SYNC, 'a list file written with the wrong line endings and read as changed for ever',
     '\t\t\t\t\tput(out, id + "/" + name, text.replace("\\r\\n", "\\n"));', '\t\t\t\t\tput(out, id + "/" + name, text);'),
    # WHAT NEVER LEAVES.
    (PROFILES, 'Display synced, so a laptop opens at a desktop\'s window size',
     '{ "plugins.dat", "qol_settings.dat", "qol_swaps.dat", "qol_grounditems.dat" };',
     '{ "plugins.dat", "qol_settings.dat", "qol_swaps.dat", "qol_grounditems.dat", "display.properties" };'),
    (PROFILES, 'which profile is in use here synced',
     '\t\tfor (Map.Entry<String, String> link : links.entrySet()) {\n\t\t\tout.put("link." + link.getKey(), link.getValue());\n\t\t}\n\t\treturn out;',
     '\t\tfor (Map.Entry<String, String> link : links.entrySet()) {\n\t\t\tout.put("link." + link.getKey(), link.getValue());\n\t\t}\n\t\tout.put("last", active);\n\t\treturn out;'),
    (SYNC, "a tracker's records synced as if they were settings",
     '{ "notes", "bank-tags", "friend-notes", "inventory-tags" };',
     '{ "notes", "bank-tags", "friend-notes", "inventory-tags", "loot-tracker" };'),
    # PLUGINS WITH A FILE OPEN.
    (SYNC, "an account's plugin file swapped under it while logged in",
     '\t\t\tif (name.startsWith(DATA) && loggedIn) {', '\t\t\tif (false) {'),
    (SYNC, 'plugin files written with the plugin still running',
     '\t\t\th.restartAround(folders, new Runnable() {', '\t\t\th.restartAround(new HashSet<String>(), new Runnable() {'),
    (SYNC, 'the stores not read again after settings came down',
     '\t\tif (reload || indexChanged) {\n\t\t\th.reloadStores();', '\t\tif (false) {\n\t\t\th.reloadStores();'),
    # A SITE THAT CANNOT HELP.
    (SYNC, 'a gone sign-in asked about again every few seconds',
     '\t\tif (signedOut) {\n', '\t\tif (false) {\n'),
    (SYNC, 'undo asking the ordinary sync instead of the restore',
     'request("POST", "/launcher/settings/restore", "{}", token, timeoutMs)',
     'request("GET", "/launcher/settings", null, token, timeoutMs)'),
    (SYNC, 'the way out writing what the site answered over the closing client',
     '\t\t\tif (mode == Mode.EXIT) {\n\t\t\t\t// Nothing is written on the way out.',
     '\t\t\tif (false) {\n\t\t\t\t// Nothing is written on the way out.'),
    (SYNC, 'a deletion sent on the way out sent again at every start, a new version each time',
     '\t\t\t\t\t\thashes.put(known.getKey(), GONE);', ''),
    # HUB PLUGINS: A NAME IN THE CLOUD, THE INSTALL BY THIS COMPUTER'S OWN HUB.
    (SYNC, "the hub's plugins never put up",
     '\t\t\t\tput(out, HUB + id, HUB_INSTALLED);', ''),
    (HUB, 'a jar dropped in by hand sent as if the hub had installed it',
     '\t\treturn this.state.installedIds(this.manager.getPluginDirectory());',
     '\t\tjava.util.Set<String> all = new java.util.TreeSet<String>();\n'
     '\t\tfor (java.io.File f : this.manager.getPluginDirectory().listFiles()) {\n'
     '\t\t\tif (f.getName().endsWith(".jar")) {\n'
     '\t\t\t\tall.add(f.getName().substring(0, f.getName().length() - 4));\n'
     '\t\t\t}\n\t\t}\n\t\treturn all;'),
    (SYNC, 'a hub plugin the other computer installed never installed here',
     '(want == null ? hub.remove : hub.install).add(', '(want == null ? hub.remove : new java.util.TreeSet<String>()).add('),
    (SYNC, 'a hub plugin removed on the other computer kept here',
     '(want == null ? hub.remove : hub.install).add(', '(want == null ? new java.util.TreeSet<String>() : hub.install).add('),
    (HUB, 'a plugin built for a newer client installed by sync, to fail on its first frame',
     'if (entry.needsNewerClient() || entry.notOnPhones() || PluginManager.replacedByBuiltIn(id) != null) {',
     'if (entry.notOnPhones() || PluginManager.replacedByBuiltIn(id) != null) {'),
    (HUB, 'a hub plugin a built-in replaced installed by sync',
     'if (entry.needsNewerClient() || entry.notOnPhones() || PluginManager.replacedByBuiltIn(id) != null) {',
     'if (entry.needsNewerClient() || entry.notOnPhones()) {'),
    (SYNC, 'an install that failed settled as done, and sent back as removed',
     '\t\t\tif (after.contains(id)) {\n\t\t\t\thashes.put(HUB + id, hash(HUB_INSTALLED));',
     '\t\t\tif (true) {\n\t\t\t\thashes.put(HUB + id, hash(HUB_INSTALLED));'),
    (HUB, 'a failed download tried again from the same stale index, never fixed',
     '\t\t\t\t\tretrying |= this.failedDownloads.contains(id);\n', ''),
    (SYNC, 'a client with no hub removing every hub plugin everywhere',
     '\t\t\tif (!hasHub && known.getKey().startsWith(HUB)) {\n\t\t\t\tcontinue;\n\t\t\t}\n', ''),
    (SIDEBAR, "the hub page keeping a hub of its own, blind to sync's installs",
     'this.hubPanel = new HubPanel(manager.hub());', 'this.hubPanel = new HubPanel(new jagex2.client.plugin.hub.Hub(manager));'),
    # THE CLIENT'S HALF.
    (CLIENT, 'the client never starting the sync',
     '\t\t\tSettingsSync.start(this.plugins != null ? SettingsSync.forManager(this.plugins) : SettingsSync.direct());',
     ''),
    (CLIENT, 'closing the game not sending the last changes',
     '\t\tSettingsSync.syncOnExit(2500L);', ''),
    (CLIENT, 'logging out not syncing', '\t\tSettingsSync.syncSoon();\n\t\t// System.gc() above', '\t\t// System.gc() above'),
    (PANEL, 'the sync switch and status missing from the Profiles page', '\t\tthis.rows.add(this.syncSection());', ''),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    paths = sorted(set(m[0] for m in MUTS))
    orig = dict((p, read_source(p)) for p in paths)
    _work, inside = workspace('settingssync')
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
