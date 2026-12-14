#!/usr/bin/env python3
"""Audit a concrete JDK and execute packaged FFM/PDF code in offline CentOS 7.

This never builds native code, downloads an image, or installs runtime packages.
Use --jdk-only before a glibc-2.17 native bundle is available.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile


def command(args, timeout=120):
    result = subprocess.run([str(x) for x in args], text=True, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, timeout=timeout)
    if result.returncode:
        raise RuntimeError('Command failed (exit %s): %s\n%s' % (result.returncode, args, result.stdout))
    return result.stdout


def sha256(path):
    digest = hashlib.sha256()
    with Path(path).open('rb') as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b''):
            digest.update(chunk)
    return digest.hexdigest()


def version_tuple(value):
    return tuple(int(part) for part in value.split('.'))


def elf_audit(path, ceiling):
    text = command(['readelf', '--version-info', path])
    versions = sorted(set(re.findall(r'GLIBC_(\d+(?:\.\d+)+)', text)), key=version_tuple)
    maximum = versions[-1] if versions else None
    if maximum and version_tuple(maximum) > version_tuple(ceiling):
        raise RuntimeError('%s requires GLIBC_%s, above %s' % (path, maximum, ceiling))
    dynamic = command(['readelf', '-d', path])
    return {'path': str(path), 'sha256': sha256(path), 'maximumRequiredGlibc': maximum,
            'requiredGlibcVersions': versions,
            'needed': re.findall(r'\(NEEDED\).*?\[(.*?)\]', dynamic)}


def properties(text):
    result = {}
    for line in text.splitlines():
        line = line.strip()
        if line and not line.startswith(('#', '!')) and '=' in line:
            key, value = line.split('=', 1)
            result[key.strip()] = value.strip()
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--jdk', required=True, type=Path)
    parser.add_argument('--image', default='quay.io/centos/centos:7')
    parser.add_argument('--classifier', choices=['linux-x64', 'linux-arm64'], default='linux-x64')
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--jdk-only', action='store_true')
    parser.add_argument('--ffm-probe-jar', type=Path, help='Optional precompiled Java22 libc FFM probe; never compiled in the container')
    parser.add_argument('--app-jar', type=Path)
    parser.add_argument('--runtime-classpath-file', type=Path)
    parser.add_argument('--native-jar', type=Path)
    parser.add_argument('--repository', type=Path)
    parser.add_argument('--main-class', default='cn.lihongjie.pdf.examples.GenerateInvoice')
    args = parser.parse_args()
    for tool in ['docker', 'readelf']:
        if not shutil.which(tool):
            parser.error('Required host tool missing: ' + tool)
    if not args.jdk_only and not all([args.app_jar, args.runtime_classpath_file, args.native_jar, args.repository]):
        parser.error('Packaged execution requires --app-jar, --runtime-classpath-file, --native-jar and --repository')
    jdk = args.jdk.resolve()
    if not (jdk / 'bin/java').is_file():
        parser.error('JDK bin/java missing: ' + str(jdk))
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=True)
    stage = Path(tempfile.mkdtemp(prefix='runtime-', dir=output))
    report = {'schemaVersion': 1, 'success': False, 'classifier': args.classifier,
              'glibcCeiling': '2.17', 'stage': str(stage), 'jdkOnly': args.jdk_only,
              'containerNetwork': 'none', 'containerPath': '',
              'containerUser': ('%s:%s' % (os.getuid(), os.getgid())) if hasattr(os, 'getuid') else None,
              'scope': 'CentOS 7 user-space on the Docker host kernel; not a bare-metal CentOS 7 kernel certification'}
    report_file = output / 'runtime-report.json'
    try:
        release = properties((jdk / 'release').read_text())
        report['jdkRelease'] = release
        audited = []
        for file in sorted(jdk.rglob('*')):
            if not file.is_file():
                continue
            with file.open('rb') as stream:
                if stream.read(4) != b'\x7fELF':
                    continue
            record = elf_audit(file, '2.17')
            record['path'] = str(file.relative_to(jdk))
            audited.append(record)
        if not audited:
            raise RuntimeError('No ELF JDK payload was audited')
        report['jdkElfAudit'] = audited
        report['jdkElfCount'] = len(audited)
        info = json.loads(command(['docker', 'image', 'inspect', args.image]))[0]
        expected_arch = 'amd64' if args.classifier == 'linux-x64' else 'arm64'
        if info['Architecture'] != expected_arch:
            raise RuntimeError('Container image architecture mismatch: ' + info['Architecture'])
        report['image'] = {key: info.get(key) for key in ['Id', 'RepoDigests', 'Architecture', 'Os']}
        run = ['docker', 'run', '--rm', '--network', 'none', '--env', 'PATH=',
               '--mount', 'type=bind,src=%s,dst=/opt/jdk,readonly' % jdk,
               '--mount', 'type=bind,src=%s,dst=/verify' % stage]
        if report['containerUser']:
            run[3:3] = ['--user', report['containerUser']]
        report['centosRelease'] = command(run + [info['Id'], '/bin/cat', '/etc/centos-release']).strip()
        report['runtimeGlibc'] = command(run + [info['Id'], '/usr/bin/getconf', 'GNU_LIBC_VERSION']).strip()
        if report['runtimeGlibc'] != 'glibc 2.17':
            raise RuntimeError('Expected actual glibc 2.17, loaded ' + report['runtimeGlibc'])
        report['javaVersion'] = command(run + [info['Id'], '/opt/jdk/bin/java', '-version']).strip()
        report['headlessJavaVersion'] = command(run + [info['Id'], '/opt/jdk/bin/java', '-Djava.awt.headless=true', '-version']).strip()
        if args.ffm_probe_jar:
            probe = args.ffm_probe_jar.resolve()
            probe_dir = stage / 'probe'
            probe_dir.mkdir()
            shutil.copyfile(probe, probe_dir / 'ffm-probe.jar')
            report['ffmProbeJar'] = {'path': str(probe), 'sha256': sha256(probe)}
            report['ffmProbeOutput'] = command(run + [info['Id'], '/opt/jdk/bin/java',
                '--enable-native-access=ALL-UNNAMED', '-cp', '/verify/probe/ffm-probe.jar',
                'cn.lihongjie.pdf.runtimeprobe.RuntimeFfmProbe']).strip()
        if not args.jdk_only:
            native_jar = args.native_jar.resolve()
            app_jar = args.app_jar.resolve()
            with zipfile.ZipFile(app_jar) as archive:
                if args.main_class.replace('.', '/') + '.class' not in archive.namelist():
                    raise RuntimeError('The requested main class is absent from the app JAR')
            audit_dir = stage / 'native-audit'
            audit_dir.mkdir()
            prefix = 'META-INF/native/' + args.classifier + '/'
            native_records = []
            with zipfile.ZipFile(native_jar) as archive:
                manifest = properties(archive.read(prefix + 'manifest.properties').decode('utf-8'))
                if manifest.get('schema.version') != '1' or manifest.get('platform') != args.classifier:
                    raise RuntimeError('Native manifest schema/platform mismatch')
                for engine, version in [('yoga', '3.2.1'), ('harfbuzz', '8.3.0')]:
                    if manifest.get(engine + '.version') != version:
                        raise RuntimeError('Unexpected ' + engine + ' version')
                    filename = manifest[engine + '.file']
                    if Path(filename).name != filename or '..' in filename:
                        raise RuntimeError('Unsafe native filename')
                    payload = archive.read(prefix + filename)
                    file = audit_dir / filename
                    file.write_bytes(payload)
                    if sha256(file) != manifest[engine + '.sha256']:
                        raise RuntimeError('Native manifest checksum mismatch: ' + engine)
                    record = elf_audit(file, '2.17')
                    record['path'] = filename
                    native_records.append(record)
            report['nativeElfAudit'] = native_records
            entries = [app_jar] + [Path(item.strip()).resolve() for item in args.runtime_classpath_file.read_text().split(os.pathsep) if item.strip()]
            jars, ignored = [], []
            for path in entries:
                if path.suffix == '.jar' and path.is_file():
                    if path not in jars:
                        jars.append(path)
                else:
                    ignored.append(str(path))
            if native_jar not in jars:
                jars.append(native_jar)
            lib = stage / 'lib'
            lib.mkdir()
            staged = []
            for index, path in enumerate(jars):
                with zipfile.ZipFile(path) as archive:
                    if path != native_jar and any(name.startswith(prefix) for name in archive.namelist()):
                        raise RuntimeError('Another JAR embeds host natives and could shadow the verified CentOS 7 bundle: ' + str(path))
                destination = lib / ('%03d-%s' % (index, path.name))
                shutil.copyfile(path, destination)
                staged.append({'source': str(path), 'file': destination.name, 'sha256': sha256(destination)})
            report['jars'] = staged
            report['ignoredClasspathDirectories'] = ignored
            (stage / 'output').mkdir()
            (stage / 'cache').mkdir()
            repository = args.repository.resolve()
            cmd = run + ['--mount', 'type=bind,src=%s,dst=/repository,readonly' % repository,
                         info['Id'], '/opt/jdk/bin/java', '--enable-native-access=ALL-UNNAMED',
                         '-Djava.awt.headless=true', '-Djava.io.tmpdir=/verify/cache',
                         '-cp', '/verify/lib/*', args.main_class,
                         '/verify/output/runtime-smoke.pdf', '/repository']
            report['javaCommand'] = cmd
            report['applicationOutput'] = command(cmd, timeout=180)
            pdf = stage / 'output/runtime-smoke.pdf'
            if not pdf.is_file() or not pdf.read_bytes().startswith(b'%PDF-'):
                raise RuntimeError('The packaged application did not produce a PDF')
            report['pdf'] = {'path': str(pdf), 'bytes': pdf.stat().st_size, 'sha256': sha256(pdf)}
            report['extractedLibraries'] = [str(file.relative_to(stage)) for file in (stage / 'cache').rglob('*')
                if file.is_file() and ('.so' in file.name or file.suffix == '.dylib' or file.suffix == '.dll')]
            if len(report['extractedLibraries']) < 2:
                raise RuntimeError('Expected both packaged engines to be extracted into the fresh runtime cache')
        report['success'] = True
        print('PASS CentOS 7 / glibc 2.17 JDK audit and ' + ('JDK startup' if args.jdk_only else 'offline JAR-only FFM/PDF execution'))
    except Exception as failure:
        report['error'] = str(failure)
        print('FAIL: ' + str(failure), file=sys.stderr)
    finally:
        report_file.write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
        print('Evidence: ' + str(report_file))
    return 0 if report['success'] else 1


if __name__ == '__main__':
    raise SystemExit(main())
