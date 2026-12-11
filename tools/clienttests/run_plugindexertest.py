#!/usr/bin/env python3
"""Test for the hub's plugin converter, android/buildSrc's PluginDexer (DeathPlateau-Bugs#220).

The plugin repository's CI runs the converter over every plugin it publishes, and what comes out
is what a phone downloads and runs. So this checks the two things that matter about it:

  - what it MAKES: a jar a phone's loader can read (the manifest it looks for, classes.dex, the
    plugin's own files), with the desktop calls moved onto the shim, the same bytes every run;
  - what it REFUSES: a plugin that reaches something a phone does not have - a Swing window, a JDK
    class Android lacks, a desktop-only part of the client - or that brings a class of the
    client's own. Each of those would install on a phone and then fail the moment it ran.

The plugins it converts are real ones: the two examples in plugins/src, and small ones written
below, each compiled against the client compiled here, the way the plugin repository builds them.

The converter's own classes are compiled here from android/buildSrc on every run, so the test is
of the source as it stands; the jar the APK build packs (../gradlew -p android pluginDexer) is
only where the phone's classes and ASM come from. Needs an Android SDK (ANDROID_HOME, or
android/local.properties) for android.jar and d8; without one it is skipped (exit 2).

    python3 tools/clienttests/run_plugindexertest.py
"""
import hashlib
import os
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SRC = os.path.join(ROOT, 'src/main/java')
LAUNCHER_SRC = os.path.join(ROOT, 'launcher/src')
PLUGIN_SRC = os.path.join(ROOT, 'plugins/src')
TOOLING = os.path.join(ROOT, 'android/buildSrc/src/main/java/deathplateau/tooling')
DEXER_SOURCES = ('Relocation.java', 'Linkage.java', 'PluginDexer.java')

NOT_FOR_PHONES = 3

fails = 0


def check(ok, what):
    global fails
    print(('  ok   ' if ok else 'FAIL   ') + what)
    if not ok:
        fails += 1


def run(*cmd, **kwargs):
    return subprocess.run(list(cmd), capture_output=True, text=True, **kwargs)


def java_sources(*roots):
    found = []
    for root in roots:
        for base, _, files in os.walk(root):
            found += [os.path.join(base, f) for f in files if f.endswith('.java')]
    return found


def find_sdk():
    sdk = os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT')
    if not sdk:
        props = os.path.join(ROOT, 'android/local.properties')
        if os.path.isfile(props):
            for line in open(props, encoding='utf-8'):
                if line.startswith('sdk.dir='):
                    sdk = line.split('=', 1)[1].strip()
    if not sdk or not os.path.isdir(sdk):
        return None
    return sdk


def newest(path_glob_dir, prefix):
    """The highest released version under path_glob_dir: prefix then dotted numbers only.

    Previews and extension levels (android-Baklava, android-36-ext19, 36.0.0-rc1) are passed
    over, not compared: an SDK, like the CI runner's, can hold several, and a name with letters
    in it cannot be ordered against plain numbers.
    """
    if not os.path.isdir(path_glob_dir):
        return None
    plain = re.compile(re.escape(prefix) + r'(\d+(?:\.\d+)*)$')
    found = [(tuple(int(x) for x in m.group(1).split('.')), n)
             for n in os.listdir(path_glob_dir) for m in [plain.match(n)] if m]
    return os.path.join(path_glob_dir, max(found)[1]) if found else None


def find_dexer_jar(sdk):
    """The packed dexer: DP_PLUGIN_DEXER, or this checkout's build, built if it is not there."""
    given = os.environ.get('DP_PLUGIN_DEXER')
    if given:
        return given if os.path.isfile(given) else None
    jar = os.path.join(ROOT, 'android/build/dexer/plugin-dexer.jar')
    gradlew = os.path.join(ROOT, 'gradlew')
    if os.path.isfile(gradlew):
        r = run(gradlew, '-p', 'android', 'pluginDexer', '-q', cwd=ROOT)
        if r.returncode != 0:
            print(r.stdout[-3000:] + r.stderr[-3000:])
            raise SystemExit('run_plugindexertest: ../gradlew -p android pluginDexer failed')
    return jar if os.path.isfile(jar) else None


# Plugins written for the test, each the smallest thing that shows one behaviour.
HEADER = '''package dexertest;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
'''

TEST_PLUGINS = {
    # A desktop call that a phone does have, through the shim.
    'ColourPlugin': HEADER + '''
@PluginDescriptor(name = "Colour", description = "", key = "colour")
public final class ColourPlugin extends Plugin {
	int red;
	protected void startUp() {
		java.awt.Color c = new java.awt.Color(10, 20, 30);
		this.red = c.getRed();
	}
}
''',
    # A Swing window: the shim has no JFrame.
    'SwingPlugin': HEADER + '''
@PluginDescriptor(name = "Swing", description = "", key = "swing")
public final class SwingPlugin extends Plugin {
	protected void startUp() {
		javax.swing.JFrame frame = new javax.swing.JFrame("a window");
		frame.setVisible(true);
	}
}
''',
    # A JDK class Android does not have.
    'ManagementPlugin': HEADER + '''
@PluginDescriptor(name = "Management", description = "", key = "management")
public final class ManagementPlugin extends Plugin {
	long up;
	protected void startUp() {
		this.up = java.lang.management.ManagementFactory.getRuntimeMXBean().getUptime();
	}
}
''',
    # A desktop-only part of the client: the launcher is left out of the APK.
    'LauncherPlugin': HEADER + '''
@PluginDescriptor(name = "Launcher", description = "", key = "launcher")
public final class LauncherPlugin extends Plugin {
	Class<?> launcher;
	protected void startUp() {
		this.launcher = lostcity.Launcher.class;
	}
}
''',
    # A class the shim has, and a method of it the shim does not: Color.brighter.
    'BrighterPlugin': HEADER + '''
@PluginDescriptor(name = "Brighter", description = "", key = "brighter")
public final class BrighterPlugin extends Plugin {
	java.awt.Color c;
	protected void startUp() {
		this.c = new java.awt.Color(10, 20, 30).brighter();
	}
}
''',
    # A plugin with an inner class, and a helper class, in a jar with no manifest.
    'PairPlugin': HEADER + '''
@PluginDescriptor(name = "Pair", description = "", key = "pair")
public final class PairPlugin extends Plugin {
	int n;
	protected void startUp() {
		new Runnable() {
			public void run() {
				PairPlugin.this.n = PairHelper.twice(21);
			}
		}.run();
	}
}
''',
    'PairHelper': '''package dexertest;
public final class PairHelper {
	public static int twice(int n) {
		return n * 2;
	}
}
''',
}


def make_jar(path, classes_dir, entries, manifest_class=None, extra=None):
    """A desktop plugin jar, as the plugin repository packs one."""
    with zipfile.ZipFile(path, 'w', zipfile.ZIP_DEFLATED) as z:
        if manifest_class is not None:
            z.writestr('META-INF/MANIFEST.MF',
                       'Manifest-Version: 1.0\nPlugin-Class: %s\n\n' % manifest_class)
        for entry in entries:
            with open(os.path.join(classes_dir, entry), 'rb') as f:
                z.writestr(entry, f.read())
        for name, data in (extra or {}).items():
            z.writestr(name, data)


def class_entries(classes_dir, prefix):
    out = []
    for base, _, files in os.walk(classes_dir):
        for name in files:
            entry = os.path.relpath(os.path.join(base, name), classes_dir).replace(os.sep, '/')
            stem = entry[:-len('.class')]
            if entry.endswith('.class') and (stem == prefix or stem.startswith(prefix + '$')):
                out.append(entry)
    return sorted(out)


def manifest_of(jar):
    with zipfile.ZipFile(jar) as z:
        text = z.read('META-INF/MANIFEST.MF').decode('utf-8')
    values = {}
    for line in text.replace('\r\n', '\n').split('\n'):
        if ': ' in line:
            k, v = line.split(': ', 1)
            values[k] = v
    return values


def main():
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_plugindexertest: needs javac and java on PATH')
    sdk = find_sdk()
    if not sdk:
        print('SKIP: no Android SDK (set ANDROID_HOME, or sdk.dir in android/local.properties)')
        return 2
    platform = newest(os.path.join(sdk, 'platforms'), 'android-')
    tools = newest(os.path.join(sdk, 'build-tools'), '')
    android_jar = platform and os.path.join(platform, 'android.jar')
    d8 = tools and os.path.join(tools, 'lib/d8.jar')
    dexdump = tools and os.path.join(tools, 'dexdump')
    if not android_jar or not os.path.isfile(android_jar) or not d8 or not os.path.isfile(d8):
        print('SKIP: the Android SDK has no platform or no build tools')
        return 2
    dexer_jar = find_dexer_jar(sdk)
    if not dexer_jar:
        raise SystemExit('run_plugindexertest: no plugin-dexer.jar (../gradlew -p android pluginDexer)')

    work = tempfile.mkdtemp(prefix='dexertest')
    try:
        # The converter, from source, ahead of the packed jar on the classpath.
        dexer_classes = os.path.join(work, 'dexer-classes')
        os.makedirs(dexer_classes)
        r = run(javac, '-nowarn', '-cp', dexer_jar, '-d', dexer_classes,
                *[os.path.join(TOOLING, s) for s in DEXER_SOURCES])
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit('run_plugindexertest: the converter does not compile')
        dexer_cp = dexer_classes + os.pathsep + dexer_jar

        def dex(src, dst):
            r = run(java, '-cp', dexer_cp, 'deathplateau.tooling.PluginDexer',
                    '--android-jar', android_jar, '--d8', d8, src, dst)
            return r.returncode, r.stdout + r.stderr

        classes = os.path.join(work, 'client')
        os.makedirs(classes)
        r = run(javac, '-nowarn', '-d', classes, *java_sources(SRC, LAUNCHER_SRC))
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit('run_plugindexertest: the client does not compile')

        plugins = os.path.join(work, 'plugins')
        os.makedirs(plugins)
        test_src = os.path.join(work, 'test-src', 'dexertest')
        os.makedirs(test_src)
        for name, text in TEST_PLUGINS.items():
            with open(os.path.join(test_src, name + '.java'), 'w', encoding='utf-8') as f:
                f.write(text)
        r = run(javac, '-nowarn', '--release', '8', '-cp', classes, '-d', plugins,
                *(java_sources(PLUGIN_SRC) + java_sources(os.path.dirname(test_src))))
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit('run_plugindexertest: the plugins do not compile')
        print('client, converter and plugins compile')

        jars = os.path.join(work, 'jars')
        os.makedirs(jars)

        def jar_for(name, cls, manifest=True, extra=None, classes_dir=plugins):
            path = os.path.join(jars, name + '.jar')
            make_jar(path, classes_dir, class_entries(classes_dir, cls.replace('.', '/')),
                     cls if manifest else None, extra)
            return path

        print()
        print('1. the example plugins convert')
        for cls in ('deathplateau.plugins.CoordinatesPlugin', 'deathplateau.plugins.XpTrackerPlugin'):
            short = cls.rsplit('.', 1)[1]
            src = jar_for(short, cls, extra={'deathplateau/plugins/%s.txt' % short: b'a file of its own\n'})
            out = os.path.join(jars, short + '-android.jar')
            code, said = dex(src, out)
            check(code == 0 and os.path.isfile(out), '%s converts (exit %d)' % (short, code))
            if code != 0:
                print(said[-2000:])
                continue
            with zipfile.ZipFile(out) as z:
                names = z.namelist()
                infos = z.infolist()
            check(names[0] == 'META-INF/MANIFEST.MF',
                  '%s: the manifest is the first entry, where a jar reader looks' % short)
            check('classes.dex' in names, '%s: has classes.dex' % short)
            check(not [n for n in names if n.endswith('.class')],
                  '%s: no class files left in it (a phone cannot load them)' % short)
            check('deathplateau/plugins/%s.txt' % short in names,
                  "%s: the plugin's own files come along" % short)
            m = manifest_of(out)
            check(m.get('Plugin-Class') == cls,
                  '%s: Plugin-Class names the plugin, for the phone\'s loader' % short)
            with open(src, 'rb') as f:
                want = hashlib.sha256(f.read()).hexdigest()
            check(m.get('Dexed-From-Sha256') == want,
                  '%s: the manifest names the desktop jar it came from' % short)
            check(all(i.date_time == (1980, 1, 1, 0, 0, 0) for i in infos),
                  '%s: every entry carries the one fixed time' % short)
            again = os.path.join(jars, short + '-again.jar')
            dex(src, again)
            with open(out, 'rb') as a, open(again, 'rb') as b:
                check(a.read() == b.read(), '%s: converting it twice gives the same bytes' % short)
            if dexdump and os.path.isfile(dexdump):
                with zipfile.ZipFile(out) as z:
                    z.extract('classes.dex', os.path.join(work, short))
                d = run(dexdump, os.path.join(work, short, 'classes.dex')).stdout
                check("Class descriptor  : 'L%s;'" % cls.replace('.', '/') in d,
                      '%s: the dex holds the plugin class' % short)

        print()
        print('2. desktop calls a phone has go to the shim')
        out = os.path.join(jars, 'colour-android.jar')
        code, said = dex(jar_for('colour', 'dexertest.ColourPlugin'), out)
        check(code == 0, 'a plugin using java.awt.Color converts (exit %d)' % code)
        if code == 0 and dexdump and os.path.isfile(dexdump):
            with zipfile.ZipFile(out) as z:
                z.extract('classes.dex', os.path.join(work, 'colour'))
            d = run(dexdump, '-d', os.path.join(work, 'colour', 'classes.dex')).stdout
            check('Lshim/java/awt/Color;' in d, 'its Color is the shim\'s Color')
            check('Ljava/awt/' not in d, 'nothing in it still names java.awt')
        elif code != 0:
            print(said[-2000:])

        print()
        print('3. a plugin a phone cannot run is refused, saying why')
        for name, cls, needle, what in (
                ('swing', 'dexertest.SwingPlugin', 'shim/javax/swing/JFrame', 'a Swing window'),
                ('brighter', 'dexertest.BrighterPlugin', 'shim/java/awt/Color.brighter',
                 'a method the shim does not have'),
                ('management', 'dexertest.ManagementPlugin', 'java/lang/management/ManagementFactory',
                 'a JDK class Android lacks'),
                ('launcher', 'dexertest.LauncherPlugin', 'lostcity/Launcher',
                 'a desktop-only part of the client')):
            out = os.path.join(jars, name + '-android.jar')
            code, said = dex(jar_for(name, cls), out)
            check(code == NOT_FOR_PHONES, '%s: refused as not for phones (exit %d)' % (what, code))
            check(needle in said, '%s: the refusal names %s' % (what, needle))
            check(not os.path.exists(out), '%s: nothing is written' % what)

        # A jar carrying a class the phone already has: the parent loader's copy would win.
        fake = os.path.join(jars, 'shadow.jar')
        with zipfile.ZipFile(fake, 'w') as z:
            z.writestr('META-INF/MANIFEST.MF',
                       'Manifest-Version: 1.0\nPlugin-Class: jagex2.client.plugin.Plugin\n\n')
            with open(os.path.join(classes, 'jagex2/client/plugin/Plugin.class'), 'rb') as f:
                z.writestr('jagex2/client/plugin/Plugin.class', f.read())
        code, said = dex(fake, os.path.join(jars, 'shadow-android.jar'))
        check(code == NOT_FOR_PHONES and 'jagex2/client/plugin/Plugin' in said,
              "a jar bringing the client's own Plugin class is refused (exit %d)" % code)

        print()
        print('4. a jar that does not say which classes are plugins')
        src = os.path.join(jars, 'pair.jar')
        make_jar(src, plugins, class_entries(plugins, 'dexertest/PairPlugin')
                 + class_entries(plugins, 'dexertest/PairHelper'), None)
        out = os.path.join(jars, 'pair-android.jar')
        code, said = dex(src, out)
        check(code == 0, 'converts (exit %d)' % code)
        if code == 0:
            check(manifest_of(out).get('Plugin-Class') == 'dexertest.PairHelper,dexertest.PairPlugin',
                  'Plugin-Class lists every top-level class, as the desktop loader would have looked'
                  ' at them (got %r)' % manifest_of(out).get('Plugin-Class'))

        print()
        print('5. what is not a plugin jar at all')
        bad = os.path.join(jars, 'lies.jar')
        make_jar(bad, plugins, class_entries(plugins, 'dexertest/ColourPlugin'), 'dexertest.NotThere')
        code, said = dex(bad, os.path.join(jars, 'lies-android.jar'))
        check(code == 1 and 'dexertest.NotThere' in said,
              'a manifest naming a class the jar does not have fails (exit %d)' % code)
        junk = os.path.join(jars, 'junk.jar')
        with open(junk, 'wb') as f:
            f.write(b'not a jar')
        code, said = dex(junk, os.path.join(jars, 'junk-android.jar'))
        check(code == 1, 'a file that is not a jar fails (exit %d)' % code)
        empty = os.path.join(jars, 'empty.jar')
        with zipfile.ZipFile(empty, 'w') as z:
            z.writestr('README.txt', 'no classes')
        code, said = dex(empty, os.path.join(jars, 'empty-android.jar'))
        check(code == 1 and 'has no classes in it' in said,
              'a jar with no classes fails, saying so rather than leaving D8 to stumble (exit %d)' % code)

        print()
        print('%d failure%s' % (fails, '' if fails == 1 else 's'))
        return 0 if fails == 0 else 1
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
