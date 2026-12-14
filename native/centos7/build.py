#!/usr/bin/env python3
"""Build Linux x64 native packages on pinned CentOS7/GCC11 with GLIBC <= 2.17."""
import argparse
import importlib.util
import json
import os
from pathlib import Path
import platform
import shutil
import subprocess
import sys
import tempfile
import urllib.request

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[1]
DEFAULT_IMAGE='dsl-pdf-java-centos7-builder:gcc11-11.2.1'

def run(command):
    print('+ '+' '.join(map(str,command)),flush=True)
    subprocess.run(list(map(str,command)),check=True)

def main(argv=None):
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output',default=str(ROOT/'build/native-centos7/linux-x64'))
    parser.add_argument('--cache',default=str(ROOT/'build/native-centos7-cache'))
    parser.add_argument('--repository',default=str(ROOT))
    parser.add_argument('--jobs',type=int,default=3)
    parser.add_argument('--image-name',default=DEFAULT_IMAGE)
    parser.add_argument('--skip-image-build',action='store_true')
    args=parser.parse_args(argv)
    if platform.system()!='Linux' or platform.machine().lower() not in ('x86_64','amd64'):
        parser.error('This helper is Linux x64 only; ARM64 has a separate baseline')
    if args.jobs<1:parser.error('--jobs must be positive')
    if not shutil.which('docker'):parser.error('Docker is required to build the CentOS7 package')
    repository=Path(args.repository).resolve();cache=Path(args.cache).resolve();output=Path(args.output).resolve()
    cache.mkdir(parents=True,exist_ok=True);output.mkdir(parents=True,exist_ok=True)
    spec=importlib.util.spec_from_file_location('dsl_pdf_native_build',repository/'native/build_native.py')
    native=importlib.util.module_from_spec(spec);spec.loader.exec_module(native)
    pins=json.loads((HERE/'toolchain-pins.json').read_text())
    if pins['baseImage'] not in (HERE/'Dockerfile').read_text():raise ValueError('Docker base digest differs from toolchain pin')
    if not args.skip_image_build:
        with tempfile.TemporaryDirectory(prefix='docker-context-',dir=cache) as temporary:
            context=Path(temporary);(context/'rpms').mkdir();shutil.copyfile(HERE/'Dockerfile',context/'Dockerfile')
            for name,pin in pins['rpms'].items():
                archive=cache/'rpms'/name;archive.parent.mkdir(exist_ok=True)
                if not archive.exists():
                    print('Downloading pinned '+name,flush=True)
                    download=archive.with_suffix('.download')
                    with urllib.request.urlopen(pin['url'],timeout=90) as source,download.open('wb') as target:shutil.copyfileobj(source,target)
                    if native.sha256(download)!=pin['sha256']:raise ValueError('Toolchain SHA-256 mismatch: '+name)
                    download.replace(archive)
                if native.sha256(archive)!=pin['sha256']:raise ValueError('Corrupt toolchain cache: '+name)
                shutil.copyfile(archive,context/'rpms'/name)
            (context/'rpms/SHA256SUMS').write_text(''.join(f'{pin["sha256"]}  {name}\n' for name,pin in pins['rpms'].items()),encoding='ascii')
            run(['docker','build','--network','none','--tag',args.image_name,context])
    else:run(['docker','image','inspect',args.image_name])
    for engine,pin in native.read_pins().items():
        if engine=='schemaVersion':continue
        filename=f'{engine}-{pin["revision"]}.tar.gz';destination=cache/'archives'/filename
        existing=repository/'build/native-cache/archives'/filename
        if not destination.exists() and existing.is_file() and native.sha256(existing)==pin['sha256']:
            destination.parent.mkdir(exist_ok=True);shutil.copyfile(existing,destination)
        native.verified_archive(engine,pin,cache/'archives')
    run(['docker','run','--rm','--network','none','--user',f'{os.getuid()}:{os.getgid()}',
        '--mount',f'type=bind,src={repository},dst=/workspace,readonly',
        '--mount',f'type=bind,src={cache},dst=/native-cache',
        '--mount',f'type=bind,src={output},dst=/native-output',
        args.image_name,'/opt/python/cp311-cp311/bin/python','/workspace/native/build_native.py',
        '--output','/native-output','--cache','/native-cache','--platform','linux-x64',
        '--jobs',str(args.jobs),'--max-glibc','2.17'])
    report=json.loads((output/'manifest.json').read_text())
    report['centos7Build']={'baseImage':pins['baseImage'],'toolchain':pins['baseline'],
        'rpmMetadata':pins['metadata'],'rpmPackages':pins['rpms']}
    (output/'manifest.json').write_text(json.dumps(report,indent=2)+'\n')
    print('CentOS7-compatible native package: '+str(output),flush=True)
    return 0

if __name__=='__main__':
    try:raise SystemExit(main())
    except (OSError,ValueError,RuntimeError,subprocess.SubprocessError) as failure:
        print('CentOS7 native build failed: '+str(failure),file=sys.stderr);raise SystemExit(1)
