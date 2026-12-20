import json,sys
d=json.load(open('/tmp/conv/demo_dump.json'))
q=lambda v:'NULL' if v is None else ("'"+str(v).replace("'","''")+"'") if isinstance(v,str) else ('true' if v is True else 'false' if v is False else str(v))
O=['-- VOIS# TM Insight 시드 데이터 (데모 목업과 같은 값). 녹취 파일은 앱 기동 시 SeedAudioLoader가 수신 API와 같은 경로로 적재','']
def ins(t,cols,rows):
  if not rows:return
  O.append(f"INSERT INTO {t} ({', '.join(cols)}) VALUES\n"+',\n'.join('  ('+', '.join(r)+')' for r in rows)+';\n')
KIND={'직영':'DIRECT','협력사':'PARTNER'};REC=lambda r:'STEREO' if r=='스테레오' else 'MONO'
ins('tb_center',['center_id','center_nm','center_kind','rec_layout','phase'],[[q(c['id']),q(c['name']),q(KIND[c['kind']]),q(REC(c['rec'])),str(c['phase'])] for c in d['CENTERS']])
tid=lambda c,t:f"{c}-{t.replace('팀','')}"
TEAMN={}
rows=[]
for c in d['CENTERS']:
  for t in c['teams']:TEAMN[c['name']+' '+t]=tid(c['id'],t);rows.append([q(tid(c['id'],t)),q(c['id']),q(c['name']+' '+t),q('L-'+tid(c['id'],t))])
ins('tb_team',['team_id','center_id','team_nm','leader_user_id'],rows)
ins('tb_agent',['agent_id','team_id','agent_no','display_nm','real_nm_masked','career_yrs','data_src'],[[q(a['id']),q(TEAMN[a['team']]),str(a['no']),q(a['name']),q(a['real']),str(a['yrs']),q('MOCK')] for a in d['AGENTS']])
U=[[q('qa01'),q('QA 관리자'),q('QA'),'NULL','NULL','NULL'],[q('sysadmin'),q('시스템 관리자'),q('SYSADMIN'),'NULL','NULL','NULL']]
for c in d['CENTERS']:
  U.append([q('CM-'+c['id']),q(c['name']+'장'),q('PARTNER' if c['kind']=='협력사' else 'CENTER'),q(c['id']),'NULL','NULL'])
  for t in c['teams']:U.append([q('L-'+tid(c['id'],t)),q(c['name']+' '+t+'장'),q('LEADER'),q(c['id']),q(tid(c['id'],t)),'NULL'])
for a in d['AGENTS']:U.append([q('U-'+a['id']),q(a['name']),q('AGENT'),q(a['center']),q(TEAMN[a['team']]),q(a['id'])])
ins('tb_app_user',['user_id','user_nm','role_cd','center_id','team_id','agent_id'],U)
ins('tb_product',['prod_cd','prod_nm','prod_grp'],[[q(p['id']),q(p['name']),q(p['grp'])] for p in d['PRODUCTS']])
RB=[('SALE-v2026.12',d['RUBV'],'SUB',d['RUB_SALE']),('TM-v2026.12','AIG TM 미청약 콜 평가 기준 v2026.12','NONSUB',d['RUB_TM'])]
ins('tb_rubric',['rubric_id','rubric_nm','call_type','version','valid_from'],[[q(r),q(n),q(t),q('v2026.12'),q('2026-12-01')] for r,n,t,_ in RB])
IT=[];CK=[]
for r,_,_,items in RB:
  for i,it in enumerate(items):
    IT.append([q(r),q(it['id']),str(i+1),q(it['n']),q(it['b']),q(bool(it.get('crit'))),str(sum(x[2] for x in it['c']))])
    for j,cc in enumerate(it['c']):CK.append([q(r),q(it['id']),q(cc[0]),str(j+1),q(cc[1]),str(cc[2])])
ins('tb_rubric_item',['rubric_id','item_id','seq','item_nm','basis','critical_yn','max_pts'],IT)
ins('tb_rubric_check',['rubric_id','item_id','check_id','seq','check_nm','pts'],CK)
ins('tb_script',['script_id','prod_cd','script_nm','version','valid_from','status','src_note'],[[q(s['id']),q(s['prod']),q(s['name']),q(s['ver']),q(s['from']),q(s['st']),q(s['src'])] for s in d['SCRIPTS']])
ins('tb_script_section',['script_id','seq','section_nm','topic','std_text'],[[q(s['id']),str(i+1),q(x[0]),q(x[1]),q(x[2])] for s in d['SCRIPTS'] for i,x in enumerate(s['sec'])])
ins('tb_banword',['word','category','hit_cnt','status','suggest_note'],[[q(b[0]),q(b[1]),str(b[2]),q(b[3]),'NULL'] for b in d['BANS']]+[[q(b[0]),q(b[1]),'0',q('후보'),q(b[2])] for b in d['BAN_SUG']])
ins('tb_kms_doc',['kms_id','title','src_type','prod_cd','body'],[[q(k[0]),q(k[1]),q(k[2]),q(k[3]) if k[3] in [p['id'] for p in d['PRODUCTS']] else 'NULL',q(k[4])] for k in d['KMS']])
ins('tb_customer',['cust_id','cust_label','age','sex'],[[q(c['id']),q(c['label']),str(c['age']),q('M' if c['sex']=='남' else 'F')] for c in d['CUSTS']])
# 성과 기준값 (데모와 같은 식)
ST=[]
for a in d['AGENTS']:
  n=a['no'];wd=2+((n*37)%50)/10;keep=86+((n*13)%110)/10;later=4+((n*7)%90)/10
  ST.append([q(a['id']),q('2026-12'),f"{a['conv']:.2f}",f"{a['qa']:.2f}",'20',f"{wd:.2f}",f"{keep:.2f}",f"{later:.2f}",f"{a['ef']:.2f}",q('MOCK')])
ins('tb_agent_stat',['agent_id','stat_month','conv_rate','qa_base','qa_base_n','wd_rate','keep_rate','later_rate','eff_score','data_src'],ST)
# 콜
CT=lambda t:'LIVE' if '통화 중' in t else ('NONSUB' if t=='미청약' else 'SUB')
def ts(t,fallback):
  import re
  m=re.match(r'(\d\d)-(\d\d) (\d\d):(\d\d)',t or '')
  return q(f"2026-{m[1]}-{m[2]} {m[3]}:{m[4]}:00+09") if m else q(fallback)
FB={'C7':'2026-12-20 10:00:00+09','C8':'2026-12-20 16:00:00+09'}
CR=[];UT=[]
for k,c in d['CALLS'].items():
  meta={'demo_key':k,'note':'시연 대본 콜. 평가 결과는 AI 실행으로만 생성'}
  CR.append([q(c['id']),q(k),q('SEED'),q(c['agent']),q(c['prod']),q(CT(c['type'])),ts(c['time'],FB.get(k)),f"{c.get('durS') or 0:.2f}",str(c['age']),q(c['age']>=65),q(REC(c['rec'])),q('RECEIVED'),'NULL','NULL',q(json.dumps(meta,ensure_ascii=False))])
  u=c['u']
  for i,x in enumerate(u):
    st=x.get('ts');en=x.get('te') or (u[i+1].get('ts') if i+1<len(u) else c.get('durS'))
    UT.append([q(c['id']),str(i),q('AGENT' if x['s']=='a' else 'CUST'),str(int(st*1000)) if st is not None else 'NULL',str(int(en*1000)) if en else 'NULL',q(x['x'])])
seen={c['id'] for c in d['CALLS'].values()}
for x in d['QUEUE0']:
  if x.get('key') or x['id'] in seen:continue
  seen.add(x['id'])
  meta={'mock':True,'score':x['score'],'risk':x['risk'],'conf':x['conf'],'low_item':x['lowItem'],'due_days':x['due'],'note':'화면 예시 목업 콜 (녹취/전사 없음)'}
  CR.append([q(x['id']),'NULL',q('MOCK'),q(x['agent']),q(x['prod']),q(CT(x['type'])),ts(x['time'],'2026-12-19 09:00:00+09'),'NULL',str(x['age']),q(bool(x['elder'])),q(REC(x['rec'])),q('REVIEW'),'NULL','NULL',q(json.dumps(meta,ensure_ascii=False))])
ins('tb_call',['call_id','src_call_id','data_src','agent_id','prod_cd','call_type','call_start_at','dur_sec','cust_age','elder_yn','rec_layout','status','score','risk_nm','mock_meta'],CR)
ins('tb_utterance',['call_id','seq','speaker','start_ms','end_ms','text_masked'],UT)
ins('tb_batch_schedule',['schedule_id','night_start','night_end','goal_time','micro_every_min','day_from','day_to','par_day','par_night'],[[q('MAIN'),q('22:00'),q('06:00'),q('06:00'),'30',q('09:00'),q('21:00'),'4','16']])
ins('tb_setting',['setting_key','setting_val'],[[q('qa.threshold'),q('80')],[q('appeal.rules'),q(json.dumps({'window_days':7,'max_per_call':3,'lead_days':3,'qa_days':5},ensure_ascii=False))],[q('storage.media'),q(json.dumps({'type':'DB','note':'S3 전환 시 application.yml vois.storage.type=s3'},ensure_ascii=False))]])
ins('tb_transfer',['xfer_dt','center_id','sent_cnt','recv_cnt','missing_cnt','status'],[[q('2026-12-19'),q('seoul'),'2410','2406','4',q('MISSING')],[q('2026-12-19'),q('busan'),'1288','1285','3',q('MISSING')],[q('2026-12-19'),q('daejeon'),'702','702','0',q('OK')],[q('2026-12-19'),q('gwangju'),'708','708','0',q('OK')]])
open(sys.argv[1],'w').write('\n'.join(O))
print(len(CR),'calls',len(UT),'utts',len(U),'users')
