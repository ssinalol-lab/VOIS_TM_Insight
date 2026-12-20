import re,sys,json
sys.path.insert(0,'/tmp/conv/gen')
from schema_def import D
EXTRA_FK={'tb_rubric_check':[('rubric_id, item_id','tb_rubric_item(rubric_id, item_id)')],
 'tb_ai_eval_check':[], 'tb_appeal':[], }
def parse(c):
  left,desc=c.split('|',1);desc=desc.strip();tok=left.split()
  name,typ=tok[0],tok[1];rest=tok[2:];pk='PK' in rest;nul='NULL' in rest;fk=None;df=None
  for t in rest:
    if t.startswith('FK='):fk=t[3:]
  m=re.search(r'DEF=(\S+)',left)
  if m:df=m.group(1)
  return dict(name=name,type=typ,pk=pk,null=nul and not pk,fk=fk,default=df,desc=desc)
for t in D:t['C']=[parse(c) for c in t['cols']]
def sql():
  o=['-- VOIS# TM Insight DB 스키마 v2 (PostgreSQL 15+)','-- 생성: gen.py (schema_def.py 단일 정의)','']
  for t in D:
    lines=[]
    for c in t['C']:
      s=f"  {c['name']} {c['type']}"
      if not c['null'] and c['type']!='bigserial':s+=' NOT NULL'
      if c['default']:s+=' DEFAULT '+c['default']
      lines.append(s)
    pks=[c['name'] for c in t['C'] if c['pk']]
    lines.append(f"  CONSTRAINT pk_{t['name'][3:]} PRIMARY KEY ({', '.join(pks)})")
    for c in t['C']:
      if c['fk']:
        rt,rc=c['fk'].split('.');lines.append(f"  CONSTRAINT fk_{t['name'][3:]}_{c['name']} FOREIGN KEY ({c['name']}) REFERENCES {rt}({rc})"+(' ON DELETE CASCADE' if rt in('tb_call','tb_media_object','tb_ai_eval','tb_ingest_job','tb_rubric','tb_script','tb_appeal') and c['pk'] else ''))
    for i,(cols,ref) in enumerate(EXTRA_FK.get(t['name'],[])):lines.append(f"  CONSTRAINT fk_{t['name'][3:]}_x{i} FOREIGN KEY ({cols}) REFERENCES {ref}")
    for n,cols in t['uniq']:lines.append(f"  CONSTRAINT {n} UNIQUE ({cols})")
    o.append(f"CREATE TABLE {t['name']} (\n"+',\n'.join(lines)+"\n);")
    for n,cols in t['idx']:o.append(f"CREATE INDEX {n} ON {t['name']} ({cols});")
    q=lambda s:s.replace("'","''")
    o.append(f"COMMENT ON TABLE {t['name']} IS '{q(t['desc'])}';")
    for c in t['C']:o.append(f"COMMENT ON COLUMN {t['name']}.{c['name']} IS '{q(c['desc'])}';")
    o.append('')
  o.append(open('/tmp/conv/gen/views.sql').read())
  return '\n'.join(o)
def erd():
  o=['# VOIS# TM Insight ERD (v2)','','영역별로 나눠 그렸습니다. 모든 업무 데이터는 `tb_call.call_id`를 중심으로 연결됩니다.','']
  doms=[]
  for t in D:
    if t['dom'] not in doms:doms.append(t['dom'])
  for d in doms:
    ts=[t for t in D if t['dom']==d];names={t['name'] for t in ts}
    o+=[f'## {d}','','```mermaid','erDiagram']
    rel=set()
    for t in ts:
      for c in t['C']:
        if c['fk']:
          rt=c['fk'].split('.')[0];rel.add(f"  {rt} ||--o{{ {t['name']} : \"{c['name']}\"")
          names.add(rt)
    for t in D:
      if t['name'] in names:
        o.append(f"  {t['name']} {{")
        for c in t['C']:
          ty=re.sub(r'[\(\)\[\],]','_',c['type']).strip('_')
          o.append(f"    {ty} {c['name']}{' PK' if c['pk'] else (' FK' if c['fk'] else '')}")
        o.append('  }')
    o+=sorted(rel)+['```','']
  return '\n'.join(o)
json.dump(D,open('/tmp/conv/gen/schema_parsed.json','w'),ensure_ascii=False,indent=1)
open(sys.argv[1],'w').write(sql());open(sys.argv[2],'w').write(erd())
print(len(D),'tables',sum(len(t['C']) for t in D),'cols')
