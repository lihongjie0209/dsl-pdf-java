#!/usr/bin/env python3
"""Build pinned official engines for the actual host, ready for a native JAR."""
from __future__ import annotations
import argparse
import ctypes
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import platform
import re
import shutil
import subprocess
import sys
import tarfile
import tempfile
import time
import urllib.error
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
PIN_FILE = Path(__file__).with_name('source-pins.json')
SUPPORTED = ('linux-x64', 'linux-arm64', 'windows-x64', 'macos-x64', 'macos-arm64')
EXPECTED = {'yoga': '3.2.1', 'harfbuzz': '8.3.0'}


def host_platform(system=None, machine=None):
    system = (system or platform.system()).lower()
    machine = (machine or platform.machine()).lower()
    os_name = {'linux': 'linux', 'windows': 'windows', 'darwin': 'macos'}.get(system)
    arch = {'x86_64': 'x64', 'amd64': 'x64', 'aarch64': 'arm64', 'arm64': 'arm64'}.get(machine)
    value = f'{os_name}-{arch}'
    if value not in SUPPORTED:
        raise ValueError(f'Unsupported native host {system}/{machine}; supported: {", ".join(SUPPORTED)}')
    return value


def library_names(classifier):
    if classifier.startswith('windows-'):
        return {'yoga': 'yoga.dll', 'harfbuzz': 'harfbuzz.dll'}
    extension = '.dylib' if classifier.startswith('macos-') else '.so'
    return {engine: f'lib{engine}{extension}' for engine in EXPECTED}


def sha256(path):
    digest = hashlib.sha256()
    with Path(path).open('rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            digest.update(block)
    return digest.hexdigest()


def read_pins(path=PIN_FILE):
    pins = json.loads(Path(path).read_text(encoding='utf-8'))
    for engine, version in EXPECTED.items():
        item = pins[engine]
        if item['version'] != version or not re.fullmatch(r'[0-9a-f]{40}', item['commit']) or not re.fullmatch(r'[0-9a-f]{40}', item['revision']) or not re.fullmatch(r'[0-9a-f]{64}', item['sha256']):
            raise ValueError(f'Invalid source pin: {engine}')
        if not item['archive'].startswith('https://codeload.github.com/'):
            raise ValueError(f'Unexpected source archive origin: {engine}')
    return pins


def verified_archive(engine, pin, cache):
    cache = Path(cache)
    cache.mkdir(parents=True, exist_ok=True)
    archive = cache / f'{engine}-{pin["revision"]}.tar.gz'
    if not archive.exists():
        temporary = archive.with_suffix('.download')
        for attempt in range(3):
            try:
                print(f'Downloading immutable {engine} source {pin["revision"]}', flush=True)
                with urllib.request.urlopen(pin['archive'], timeout=90) as response, temporary.open('wb') as out:
                    shutil.copyfileobj(response, out)
                if sha256(temporary) != pin['sha256']:
                    raise ValueError(f'Source checksum mismatch for downloaded {engine}')
                temporary.replace(archive)
                break
            except (OSError, urllib.error.URLError):
                temporary.unlink(missing_ok=True)
                if attempt == 2:
                    raise
                time.sleep(attempt + 1)
    actual = sha256(archive)
    if actual != pin['sha256']:
        raise ValueError(f'Cached source checksum mismatch for {engine}: expected {pin["sha256"]}, got {actual}; remove {archive} to fetch again')
    return archive


def extract_verified(archive, destination):
    """Refresh verified regular source files; archive links are never followed."""
    destination = Path(destination)
    destination.parent.mkdir(parents=True, exist_ok=True)
    staging = Path(tempfile.mkdtemp(prefix='.native-source-', dir=destination.parent))
    try:
        root_name = None
        with tarfile.open(archive, 'r:gz') as source:
            for member in source:
                name = PurePosixPath(member.name)
                if name.is_absolute() or '..' in name.parts or not name.parts or '\\' in member.name or re.match(r'^[A-Za-z]:',member.name):
                    raise ValueError('Unsafe source archive path')
                if root_name is None:
                    root_name = name.parts[0]
                if name.parts[0] != root_name:
                    raise ValueError('Source archive has more than one root')
                target = staging.joinpath(*name.parts)
                if member.isdir():
                    target.mkdir(parents=True, exist_ok=True)
                elif member.isfile():
                    target.parent.mkdir(parents=True, exist_ok=True)
                    with source.extractfile(member) as inp, target.open('wb') as out:
                        shutil.copyfileobj(inp, out)
                    os.chmod(target, member.mode & 0o777)
                    os.utime(target, (member.mtime, member.mtime))
                elif not (member.issym() or member.islnk()):
                    raise ValueError('Unsupported source archive entry')
        if root_name is None:
            raise ValueError('Empty source archive')
        def tree_hash(directory):
            digest=hashlib.sha256()
            for file in sorted(directory.rglob('*')):
                relative=file.relative_to(directory).as_posix().encode('utf-8')
                if file.is_symlink(): digest.update(relative+b'LINK'+os.readlink(file).encode('utf-8'))
                elif file.is_file(): digest.update(relative+bytes.fromhex(sha256(file)))
            return digest.digest()
        if destination.exists() and not destination.is_symlink() and tree_hash(destination)!=tree_hash(staging/root_name):
            # Restored cache sources must be newer than separately compiled edits.
            now=time.time()
            for file in (staging/root_name).rglob('*'):
                if file.is_file(): os.utime(file,(now,now))
        if destination.is_symlink():
            raise ValueError('Refusing to replace a symlink source cache')
        if destination.exists():
            shutil.rmtree(destination)
        (staging / root_name).replace(destination)
        return destination
    finally:
        shutil.rmtree(staging, ignore_errors=True)


def run(command, **kwargs):
    print('+ ' + ' '.join(map(str, command)), flush=True)
    return subprocess.run(list(map(str, command)), check=True, **kwargs)


def audit_libraries(output, classifier, names):
    audit = {'hostSystem': platform.platform(), 'hostLibc': list(platform.libc_ver()), 'dependencyInspection': {}}
    for engine, filename in names.items():
        path = output / filename
        handle = ctypes.CDLL(str(path))
        symbols = ['YGConfigNew', 'YGNodeNewWithConfig', 'YGNodeCalculateLayout', 'YGNodeSetMeasureFunc'] if engine == 'yoga' else ['hb_shape', 'hb_ot_font_set_funcs', 'hb_buffer_add_utf16', 'hb_version_string']
        for name in symbols:
            getattr(handle, name)
        if engine == 'harfbuzz':
            handle.hb_version_string.restype = ctypes.c_char_p
            actual = handle.hb_version_string().decode('ascii')
            if actual != EXPECTED['harfbuzz']:
                raise ValueError(f'Built HarfBuzz version mismatch: {actual}')
        if classifier.startswith('linux-'):
            if not shutil.which('ldd') or not shutil.which('readelf'):
                raise RuntimeError('Linux native audit requires ldd and readelf (binutils)')
            dependencies = subprocess.check_output(['ldd', str(path)], text=True)
            if re.search(r'lib(freetype|icu|glib|gobject|graphite|stdc\+\+|gcc_s)', dependencies):
                raise ValueError(f'Unbundled optional/C++ runtime dependency in {filename}:\n{dependencies}')
            if 'musl' in dependencies.lower():
                raise ValueError('This classifier targets glibc Linux; musl needs a separate build contract')
            versions = subprocess.check_output(['readelf', '--version-info', str(path)], text=True)
            required = sorted(set(re.findall(r'GLIBC_(\d+(?:\.\d+)+)', versions)), key=lambda s: tuple(map(int, s.split('.'))))
            audit['dependencyInspection'][engine] = {'tool': 'ldd/readelf', 'dependencies': [re.sub(r'0x[0-9a-fA-F]+','<address>',line) for line in dependencies.splitlines()], 'requiredGlibc': required[-1] if required else None}
        elif classifier.startswith('macos-'):
            dependencies = subprocess.check_output(['otool', '-L', str(path)], text=True)
            for line in dependencies.splitlines()[1:]:
                name = line.strip().split(' ', 1)[0]
                if not (name.startswith('/usr/lib/') or name.startswith('/System/Library/') or name.startswith('@rpath/')):
                    raise ValueError(f'Unexpected non-system macOS dependency: {name}')
            audit['dependencyInspection'][engine] = {'tool': 'otool', 'dependencies': dependencies.splitlines(), 'deploymentTarget': '11.0'}
        else:
            dumpbin = shutil.which('dumpbin')
            if dumpbin:
                dependencies = subprocess.check_output([dumpbin, '/DEPENDENTS', str(path)], text=True, errors='replace')
                if re.search(r'\b(?:MSVCP|VCRUNTIME)\w*\.dll', dependencies, re.IGNORECASE):
                    raise ValueError('Windows artifact unexpectedly requires an external MSVC C++ runtime')
                audit['dependencyInspection'][engine] = {'tool': 'dumpbin', 'dependencies': dependencies.splitlines(), 'msvcRuntime': 'static /MT'}
            else:
                audit['dependencyInspection'][engine] = {'tool': None, 'note': 'dumpbin not on PATH; static /MT requested, loading/CTest passed'}
    return audit


def check_glibc_ceiling(audit,maximum):
    if maximum is None:return
    if not re.fullmatch(r'\d+(?:\.\d+)+',maximum):raise ValueError('Invalid --max-glibc version')
    limit=tuple(map(int,maximum.split('.')))
    for engine,details in audit['dependencyInspection'].items():
        value=details.get('requiredGlibc')
        if value and tuple(map(int,value.split('.')))>limit:
            raise ValueError(f'{engine} requires GLIBC {value}, above release ceiling {maximum}')


def write_manifests(output, classifier, pins, names, audit):
    properties = {'schema.version': '1', 'platform': classifier}
    provenance = {'schemaVersion': 1, 'platform': classifier, 'targetArchitecture': classifier.rsplit('-', 1)[1], 'engines': {}, 'runtimeBaseline': audit}
    for engine in EXPECTED:
        properties[f'{engine}.version'] = pins[engine]['version']
        properties[f'{engine}.file'] = names[engine]
        properties[f'{engine}.sha256'] = sha256(output / names[engine])
        properties[f'{engine}.source.commit'] = pins[engine]['commit']
        provenance['engines'][engine] = {**pins[engine], 'file': names[engine], 'binarySha256': properties[f'{engine}.sha256']}
    (output / 'manifest.properties').write_text(''.join(f'{key}={value}\n' for key, value in properties.items()), encoding='ascii')
    (output / 'manifest.json').write_text(json.dumps(provenance, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')


def build(args):
    classifier = host_platform()
    if args.platform and args.platform != classifier:
        raise ValueError(f'Cannot label host {classifier} binaries as {args.platform}; use a runner for the actual target')
    if platform.libc_ver()[0].lower() == 'musl':
        raise ValueError('Linux musl is not covered by the glibc native classifiers')
    if not shutil.which('cmake'):
        raise RuntimeError('CMake is required only when building native development/release artifacts')
    pins = read_pins()
    output = Path(args.output).resolve()
    cache = Path(args.cache or ROOT / 'build' / 'native-cache').resolve()
    output.mkdir(parents=True, exist_ok=True)
    (output / 'manifest.properties').unlink(missing_ok=True)
    (output / 'manifest.json').unlink(missing_ok=True)
    sources = {}
    for engine in EXPECTED:
        archive = verified_archive(engine, pins[engine], cache / 'archives')
        sources[engine] = extract_verified(archive, cache / 'sources' / f'{engine}-{pins[engine]["revision"]}')
    build_dir = cache / 'cmake' / classifier
    environment={key:os.environ.get(key,'') for key in ('CC','CXX','CFLAGS','CXXFLAGS','LDFLAGS','CMAKE_GENERATOR','CMAKE_TOOLCHAIN_FILE','VSINSTALLDIR','VCToolsInstallDir','VCToolsVersion','WindowsSDKVersion','WindowsSdkDir','VisualStudioVersion')}
    tools={}
    for key,default in [('CC','cc'),('CXX','c++')]:
        executable=shutil.which(environment[key] or default)
        if executable:
            probe=subprocess.run([executable,'--version'],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
            tools[key]={'path':str(Path(executable).resolve()),'version':probe.stdout.splitlines()[:2]}
    tools['cmake']={'path':str(Path(shutil.which('cmake')).resolve()),'version':subprocess.check_output(['cmake','--version'],text=True).splitlines()[0]}
    state={'platform':classifier,'generator':args.generator,'environment':environment,'tools':tools,
        'sourceHashes':{key:pins[key]['sha256'] for key in EXPECTED},
        'cmakeSource':sha256(Path(__file__).with_name('CMakeLists.txt')),
        'buildScript':sha256(Path(__file__))}
    state_file=build_dir/'.native-build-state.json'
    if build_dir.exists() and (not state_file.exists() or json.loads(state_file.read_text())!=state):
        print('Native toolchain/configuration changed; refreshing CMake cache',flush=True)
        shutil.rmtree(build_dir)

    command = ['cmake', '-S', Path(__file__).parent, '-B', build_dir,
               f'-DYOGA_SOURCE_DIR={sources["yoga"].as_posix()}', f'-DHARFBUZZ_SOURCE_DIR={sources["harfbuzz"].as_posix()}',
               f'-DNATIVE_OUTPUT_DIR={output.as_posix()}', '-DCMAKE_BUILD_TYPE=Release', '-DBUILD_TESTING=ON']
    if args.generator:
        command.extend(['-G', args.generator])
    if classifier.startswith('windows-') and not args.generator and not os.environ.get('CMAKE_GENERATOR'):
        command.extend(['-A', 'x64'])
    if classifier.startswith('macos-'):
        command.extend(['-DCMAKE_OSX_DEPLOYMENT_TARGET=11.0', '-DCMAKE_OSX_ARCHITECTURES=' + ('arm64' if classifier.endswith('arm64') else 'x86_64')])
    run(command)
    state_file.write_text(json.dumps(state,sort_keys=True),encoding='utf-8')
    run(['cmake', '--build', build_dir, '--config', 'Release', '--parallel', str(args.jobs)])
    run(['ctest', '--test-dir', build_dir, '-C', 'Release', '--output-on-failure'])
    names = library_names(classifier)
    for filename in names.values():
        if not (output / filename).is_file():
            raise RuntimeError(f'Native build did not produce {filename}')
    smoke=output/('native_smoke.exe' if classifier.startswith('windows-') else 'native_smoke')
    smoke.unlink(missing_ok=True)
    audit = audit_libraries(output, classifier, names)
    check_glibc_ceiling(audit,args.max_glibc)
    licenses = output / 'licenses'
    licenses.mkdir(exist_ok=True)
    for engine in EXPECTED:
        shutil.copyfile(sources[engine] / pins[engine]['license'], licenses / f'{engine}-LICENSE.txt')
    # HarfBuzz includes additional permissive copyright blocks in its source
    # files; retain these alongside its top-level COPYING rather than dropping
    # per-author notices when distributing only the compiled library.
    source_notices=set()
    for file in (sources['harfbuzz']/'src').rglob('*'):
        if file.is_file() and file.suffix in ('.h','.hh','.hpp','.c','.cc','.rl'):
            for block in re.findall(r'/\*.*?\*/',file.read_text(encoding='utf-8',errors='replace'),re.DOTALL):
                if 'copyright' in block.lower() and len(block)<20000: source_notices.add(block)
    (licenses/'harfbuzz-source-notices.txt').write_text('Upstream HarfBuzz source copyright and license notices\n\n'+'\n\n'.join(sorted(source_notices))+'\n',encoding='utf-8')
    shutil.copyfile(sources['harfbuzz']/'src/ms-use/COPYING',licenses/'harfbuzz-ms-use-COPYING.txt')
    if classifier.startswith('linux-'):
        runtime_notices=Path(__file__).with_name('third-party')
        for name,metadata in json.loads((runtime_notices/'license-sources.json').read_text()).items():
            if sha256(runtime_notices/name)!=metadata['sha256']:raise ValueError('GCC runtime license checksum mismatch')
            shutil.copyfile(runtime_notices/name,licenses/name)
    audit['toolchain']=state
    write_manifests(output, classifier, pins, names, audit)
    print(f'Verified native package ready: {output} ({classifier})', flush=True)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', required=True)
    parser.add_argument('--cache', help='Verified source and CMake cache; default root build/native-cache')
    parser.add_argument('--platform', choices=SUPPORTED, help='Assert target equals the current host; not cross-compilation')
    parser.add_argument('--jobs', type=int, default=min(4, os.cpu_count() or 2))
    parser.add_argument('--generator', help='Optional CMake generator')
    parser.add_argument('--max-glibc', help='Fail if audited required GLIBC exceeds this version, e.g. 2.28')
    args = parser.parse_args(argv)
    if args.jobs < 1:
        parser.error('--jobs must be positive')
    try:
        build(args)
    except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as failure:
        print(f'Native build failed: {failure}', file=sys.stderr)
        return 1
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
