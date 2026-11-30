#!/usr/bin/env python3
"""GPU natives (DeathPlateau-Bugs#137): the client jar carries LWJGL's native libraries for every
system the GPU plugin supports, and a player on any other is told why it will not start.

WHY IT MATTERS. LWJGL is Java over a native library of its own, which the client carries inside its
jar - one copy per system and processor - and which LWJGL picks by the Java that is running. A
player on 64-bit Windows with a 32-bit Java (common: java.com handed them out for years, and the
launcher runs the client on whatever Java runs the launcher) got "Failed to locate library:
lwjgl.dll" from release client-309, because only the 64-bit Windows set was bundled. Nothing
noticed, because nothing looked inside the jar for anything but the system it was built on.

So this asks three things:

  1. build.gradle asks for every set (read from the source, so the list cannot quietly shrink).
  2. The built jar - build/libs/rs2client-dev.jar, which release.yml publishes as client.jar - has
     the core and OpenGL library for each system, each matching the checksum LWJGL ships beside it.
  3. GpuNatives, which turns "Failed to locate library" into words, looks where LWJGL looks: one JVM
     per system, with os.name and os.arch set to that system's, against the real jar. For a system
     the client does not carry, the words say so and what to do.

    python3 tools/clienttests/run_gpunativestest.py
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
JAR = os.path.join(ROOT, 'build/libs/rs2client-dev.jar')
GRADLE = os.path.join(ROOT, 'build.gradle')
GPU_SRC = os.path.join(ROOT, 'src/gpu/java')
SRC = os.path.join(ROOT, 'src/main/java')
PLUGIN = os.path.join(GPU_SRC, 'jagex2/client/plugin/builtin/GpuPlugin.java')
LAUNCHER_SRC = os.path.join(ROOT, 'launcher/src')

# (natives set in build.gradle, folder in the jar, core file, os.name, os.arch, data model)
SUPPORTED = [
    ('natives-windows', 'windows/x64', 'lwjgl.dll', 'Windows 11', 'amd64', '64'),
    ('natives-windows-x86', 'windows/x86', 'lwjgl.dll', 'Windows 10', 'x86', '32'),
    ('natives-windows-arm64', 'windows/arm64', 'lwjgl.dll', 'Windows 11', 'aarch64', '64'),
    ('natives-linux', 'linux/x64', 'liblwjgl.so', 'Linux', 'amd64', '64'),
    ('natives-linux-arm64', 'linux/arm64', 'liblwjgl.so', 'Linux', 'aarch64', '64'),
    ('natives-macos', 'macos/x64', 'liblwjgl.dylib', 'Mac OS X', 'x86_64', '64'),
    ('natives-macos-arm64', 'macos/arm64', 'liblwjgl.dylib', 'Mac OS X', 'aarch64', '64'),
]
# Not carried: 32-bit ARM Linux (a Raspberry Pi on a 32-bit OS). The player must be told.
UNSUPPORTED = ('linux/arm32/org/lwjgl/liblwjgl.so', 'Linux', 'arm', '32', 'no OpenGL library for Linux, 32-bit Java (arm)')

bad = 0


def check(what, ok, detail=''):
    global bad
    print(('ok    ' if ok else 'FAIL  ') + what + ('' if ok or not detail else '   ' + detail))
    bad += 0 if ok else 1


def gradle_checks():
    with open(GRADLE, encoding='utf-8') as f:
        text = f.read()
    m = re.search(r"def lwjglNatives = \[([^\]]*)\]", text)
    listed = re.findall(r"'([^']+)'", m.group(1)) if m else []
    for natives, *_ in SUPPORTED:
        check('build.gradle bundles %s' % natives, natives in listed)


def plugin_checks():
    # The words only reach the player if GpuPlugin.open asks for them, before its retry with plainer
    # settings (which would fail the same way and say the bare LWJGL message).
    with open(PLUGIN, encoding='utf-8') as f:
        text = f.read()
    ask = text.find('if (GpuNatives.isNativeLoadFailure(first)) {')
    say = text.find('GpuNatives.explain(first)')
    retry = text.find('if (samples > 1 || sync) {')
    check('GpuPlugin says why LWJGL\'s library would not load, before it retries with plainer settings',
          0 <= ask < say < retry)


def jar_checks():
    with zipfile.ZipFile(JAR) as z:
        names = set(z.namelist())
        for natives, folder, core, *_ in SUPPORTED:
            opengl = core.replace('lwjgl.', 'lwjgl_opengl.')
            for path in ('%s/org/lwjgl/%s' % (folder, core), '%s/org/lwjgl/opengl/%s' % (folder, opengl)):
                if path not in names:
                    check('the jar has %s (%s)' % (path, natives), False)
                    continue
                sha1 = 'META-INF/%s.sha1' % path
                digest = hashlib.sha1(z.read(path)).hexdigest()
                shipped = z.read(sha1).decode('ascii').strip() if sha1 in names else None
                check('the jar has %s, matching LWJGL\'s checksum (%s)' % (path, natives), shipped == digest,
                      'checksum file %s' % ('missing' if shipped is None else 'says ' + shipped + ', file is ' + digest))


def lookup_checks(java, work):
    cases = [('%s/org/lwjgl/%s' % (folder, core), 'yes', 'antivirus', name, arch, model)
             for _n, folder, core, name, arch, model in SUPPORTED]
    path, name, arch, model, words = UNSUPPORTED
    cases.append((path, 'no', words, name, arch, model))
    for i, (want, carried, words, name, arch, model) in enumerate(cases):
        run = subprocess.run([java, '-Djava.awt.headless=true', '-Dos.name=' + name, '-Dos.arch=' + arch,
                              '-Dsun.arch.data.model=' + model, '-cp', work + os.pathsep + JAR, 'GpuNativesTest',
                              want, carried, words] + (['basics'] if i == 0 else []),
                             capture_output=True, text=True, cwd=work, timeout=120)
        lines = [l for l in run.stdout.splitlines() if l.startswith(('ok', 'FAIL'))]
        for l in lines:
            print(l)
        global bad
        bad += sum(1 for l in lines if l.startswith('FAIL'))
        if run.returncode != 0 and not any(l.startswith('FAIL') for l in lines):
            print(run.stderr[-3000:])
            check('GpuNativesTest runs as %s %s' % (name, arch), False)


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        print('run_gpunativestest: SKIP - needs javac and java on PATH')
        return 2
    if not os.path.isfile(JAR):
        print('run_gpunativestest: SKIP - no %s; run ./gradlew build first' % os.path.relpath(JAR, ROOT))
        return 2
    gradle_checks()
    plugin_checks()
    jar_checks()
    work = tempfile.mkdtemp(prefix='gpunatives')
    try:
        # GpuNatives from the source, not the jar's copy, so a change to it is what is tested; LWJGL
        # and DevLog come from the sources and the jar beside it.
        build = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', work, '-cp', JAR,
                                '-sourcepath', GPU_SRC + os.pathsep + SRC + os.pathsep + LAUNCHER_SRC,
                                os.path.join(GPU_SRC, 'jagex2/client/plugin/builtin/GpuNatives.java'),
                                os.path.join(HERE, 'GpuNativesTest.java')], capture_output=True, text=True)
        if build.returncode != 0:
            print(build.stderr[-4000:])
            check('GpuNativesTest compiles', False)
        else:
            lookup_checks(java, work)
    finally:
        shutil.rmtree(work, ignore_errors=True)
    print('run_gpunativestest: %s' % ('PASS' if bad == 0 else 'FAIL'))
    return 0 if bad == 0 else 1


if __name__ == '__main__':
    sys.exit(main())
