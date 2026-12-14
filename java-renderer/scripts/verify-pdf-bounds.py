#!/usr/bin/env python3
"""Independent Poppler word extraction and geometry, with explicit paired exceptions."""
from pathlib import Path
import json
import shutil
import subprocess
import xml.etree.ElementTree as ET
module = Path(__file__).resolve().parents[1]
output = module / 'compatibility' / 'output'
if not shutil.which('pdftotext'):
    raise SystemExit('Poppler pdftotext is required for independent PDF acceptance')
config = json.loads((module / 'compatibility' / 'pdf-bounds-cases.json').read_text())
known = json.loads((module / 'compatibility' / 'pdf-known-differences.json').read_text())
def read(file):
    tree = ET.fromstring(subprocess.check_output(['pdftotext', '-bbox', str(file), '-'], timeout=30))
    return [[{'text': word.text or '', 'bounds': {k:float(v) for k,v in word.attrib.items()}}
        for word in page.iter() if word.tag.endswith('word')] for page in tree.iter() if page.tag.endswith('page')]
cases=[]
for name in config:
    before, after = read(output / 'reference' / (name+'.pdf')), read(output / 'java' / (name+'.pdf'))
    problems=[]
    if len(before)!=len(after): problems.append('page count differs')
    if not sum(map(len,before)): problems.append('no reference words; this suite requires real text')
    for i,(a,b) in enumerate(zip(before,after)):
        if len(a)!=len(b): problems.append(f'page {i+1}: word count differs'); continue
        for x,y in zip(a,b):
            if x['text']!=y['text']: problems.append(f'page {i+1}: text {x["text"]!r} vs {y["text"]!r}')
            if x['bounds'].keys()!=y['bounds'].keys() or any(abs(x['bounds'][k]-y['bounds'][k])>.05 for k in x['bounds']): problems.append(f'page {i+1}: bounds for {x["text"]!r} differ')
    status='match' if not problems else 'mismatch'
    if name in known:
        entry=known[name]
        if not entry.get('explanation') or entry['reference']==entry['java']: problems.append('invalid documented PDF difference')
        elif before==entry['reference'] and after==entry['java']: status='documented-difference'
        else: problems.append('paired PDF snapshots changed');status='mismatch'
    cases.append({'fixture':name,'status':status,'pages':len(after),'referenceWords':sum(map(len,before)),
        'details':problems,**({'explanation':known[name]['explanation']} if name in known else {})})
    print(('PASS' if status=='match' else 'DOCUMENTED-PDF-DIFFERENCE' if status=='documented-difference' else 'FAIL')+' independent Poppler '+name)
for name in known:
    if name not in config: raise SystemExit('Documented PDF fixture was not executed: '+name)
report={'schemaVersion':1,'geometryTolerancePt':.05,'compared':len(cases),'matched':sum(c['status']=='match' for c in cases),
    'documented':sum(c['status']=='documented-difference' for c in cases),'failed':sum(c['status']=='mismatch' for c in cases),'cases':cases}
(output/'pdf-bounds-report.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
print(f'Independent PDFs: {report["matched"]} matches / {report["documented"]} documented differences / {report["failed"]} failures')
if report['failed']: raise SystemExit(1)
