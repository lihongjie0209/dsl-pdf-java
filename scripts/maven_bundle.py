#!/usr/bin/env python3
"""Assemble, validate and optionally sign exact Maven files from successful CI."""
import argparse, hashlib, json, shutil, subprocess
from pathlib import Path
import xml.etree.ElementTree as ET
import zipfile
MODULES={'java-yoga':'yoga-java',**{'java-infra/'+n:n for n in ['native-runtime','font','font-registry','shaping','unicode','paragraph','pdf-output']},'java-renderer':'renderer-java'}
PLATFORMS=('linux-x64','linux-arm64','windows-x64','macos-x64','macos-arm64')
NS={'m':'http://maven.apache.org/POM/4.0.0'}
def digest(file,algorithm='sha256'):
    h=hashlib.new(algorithm)
    with file.open('rb') as stream:
        for chunk in iter(lambda:stream.read(65536),b''): h.update(chunk)
    return h.hexdigest()
def require(condition,message):
    if not condition: raise ValueError(message)
def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--artifacts',type=Path,required=True);parser.add_argument('--output',type=Path,required=True)
    parser.add_argument('--version',required=True);parser.add_argument('--signing-key',help='Public GPG fingerprint')
    a=parser.parse_args();require('SNAPSHOT' not in a.version,'SNAPSHOT release forbidden');require(not a.output.exists(),'Output already exists')
    repo=a.output/'repository';repo.mkdir(parents=True);published={};records=[]
    for directory,project in MODULES.items():
        build=a.artifacts/'dsl-pdf-java-linux-x64'/directory/'build';pom=build/'publications/java/pom-default.xml'
        root=ET.parse(pom).getroot();value=lambda k:root.findtext('m:'+k,namespaces=NS)
        require(value('groupId')=='cn.lihongjie' and value('version')==a.version,'Unexpected coordinates')
        artifact=value('artifactId');published[artifact]=pom;target=repo/'cn/lihongjie'/artifact/a.version;target.mkdir(parents=True)
        for field in ['name','description','url','licenses','developers','scm']:require(root.find('m:'+field,NS) is not None,'Missing POM '+field)
        shutil.copyfile(pom,target/(artifact+'-'+a.version+'.pom'))
        module=build/'publications/java/module.json';metadata=json.loads(module.read_text())
        require(metadata['component']['module']==artifact,'Wrong module identity');shutil.copyfile(module,target/(artifact+'-'+a.version+'.module'))
        for suffix in ['','-sources','-javadoc']:
            file=build/'libs'/(project+'-'+a.version+suffix+'.jar')
            with zipfile.ZipFile(file) as jar:
                require('META-INF/LICENSE.txt' in jar.namelist(),'Missing project license: '+str(file))
                require(not any(n.startswith('META-INF/native/') for n in jar.namelist()),'Core JAR must be thin')
                if suffix=='-javadoc':require('index.html' in jar.namelist(),'Missing Javadoc')
            shutil.copyfile(file,target/(artifact+'-'+a.version+suffix+'.jar'))
        for variant in metadata['variants']:
            for f in variant.get('files',[]):require(digest(target/f['url'])==f['sha256'],'Metadata hash mismatch')
    for pom in published.values():
        for dep in ET.parse(pom).getroot().findall('m:dependencies/m:dependency',NS):
            if dep.findtext('m:groupId',namespaces=NS)=='cn.lihongjie':
                require(dep.findtext('m:artifactId',namespaces=NS) in published,'Missing internal dependency')
                require(dep.findtext('m:version',namespaces=NS)==a.version,'Internal version mismatch')
    for platform in PLATFORMS:
        name='dsl-pdf-java-'+a.version+'-natives-'+platform+'.jar';file=a.artifacts/('dsl-pdf-java-'+platform)/'build/libs'/name
        prefix='META-INF/native/'+platform+'/'
        with zipfile.ZipFile(file) as jar:
            m=dict(line.split('=',1) for line in jar.read(prefix+'manifest.properties').decode().splitlines() if '=' in line and not line.startswith(('#','!')))
            require(m.get('platform')==platform,'Wrong platform');provenance=json.loads(jar.read(prefix+'manifest.json'))
            for engine,version in [('yoga','3.2.1'),('harfbuzz','8.3.0')]:
                require(m[engine+'.version']==version,'Wrong engine version')
                require(hashlib.sha256(jar.read(prefix+m[engine+'.file'])).hexdigest()==m[engine+'.sha256'],'Native checksum mismatch')
                require(len(jar.read(prefix+'licenses/'+engine+'-LICENSE.txt'))>0,'Missing engine license')
            if platform.startswith('linux-'):
                ceiling=(2,17) if platform=='linux-x64' else (2,28)
                for engine in ['yoga','harfbuzz']:
                    actual=provenance['runtimeBaseline']['dependencyInspection'][engine]['requiredGlibc']
                    require(tuple(map(int,actual.split('.')))<=ceiling,'GLIBC ceiling exceeded')
        shutil.copyfile(file,repo/'cn/lihongjie/dsl-pdf-java'/a.version/name)
    files=sorted(p for p in repo.rglob('*') if p.is_file())
    for file in files:
        if a.signing_key:
            subprocess.run(['gpg','--batch','--no-tty','--pinentry-mode','error','--local-user',a.signing_key,'--armor','--detach-sign','--output',str(file)+'.asc',str(file)],check=True,stdout=subprocess.DEVNULL,stderr=subprocess.PIPE)
            subprocess.run(['gpg','--batch','--verify',str(file)+'.asc',str(file)],check=True,stdout=subprocess.DEVNULL,stderr=subprocess.PIPE)
        for algorithm in ['md5','sha1','sha256','sha512']:Path(str(file)+'.'+algorithm).write_text(digest(file,algorithm))
        records.append({'file':str(file.relative_to(repo)),'sha256':digest(file),'bytes':file.stat().st_size})
    bundle=a.output/('dsl-pdf-java-'+a.version+'-maven-bundle.zip')
    with zipfile.ZipFile(bundle,'w',zipfile.ZIP_DEFLATED) as z:
        for f in sorted(repo.rglob('*')):
            if f.is_file():z.write(f,str(f.relative_to(repo)))
    (a.output/'bundle-manifest.json').write_text(json.dumps({'version':a.version,'modules':sorted(published),'platforms':PLATFORMS,'signed':bool(a.signing_key),'files':records,'bundleSha256':digest(bundle)},indent=2)+'\n')
    print('Verified bundle:',bundle,';',len(published),'modules;',len(PLATFORMS),'native classifiers;',len(files),'payload files')
if __name__=='__main__':main()
