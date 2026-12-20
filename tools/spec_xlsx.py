import json,re,sys
from openpyxl import Workbook
from openpyxl.styles import Font,PatternFill,Alignment,Border,Side
D=json.load(open('/tmp/conv/gen/schema_parsed.json'))
wb=Workbook();H=PatternFill('solid',fgColor='001871');HF=Font(color='FFFFFF',bold=True);th=Side(style='thin',color='BBBBBB');BD=Border(left=th,right=th,top=th,bottom=th)
def hdr(ws,cols,w):
  ws.append(cols)
  for i,c in enumerate(ws[1]):c.fill=H;c.font=HF;c.alignment=Alignment(horizontal='center',vertical='center');ws.column_dimensions[c.column_letter].width=w[i]
  ws.freeze_panes='A2'
def fmt(ws):
  for row in ws.iter_rows(min_row=2):
    for c in row:c.border=BD;c.alignment=Alignment(vertical='top',wrap_text=True)
ws=wb.active;ws.title='개요'
info=[('문서','VOIS# TM Insight DB 테이블 명세서 v2'),('대상 DBMS','PostgreSQL 15 이상 (실제 PostgreSQL 16에서 생성/적재 검증)'),('테이블/뷰',f"{len(D)}개 테이블, 화면 연동 뷰 3개 (v_agent_qa, v_review_queue, v_team_stat)"),
 ('중심 키','모든 업무 데이터는 tb_call.call_id 로 연결 (녹취, 전사, AI 평가, 조정, 재평가, 코칭, 사례, 알림)'),
 ('녹취 저장','tb_media_object(메타) + 저장소 본문. 기본은 DB(tb_media_blob), vois.storage.type=s3 로 바꾸면 S3에 저장. 화면/API는 같음'),
 ('수신 경로','연동 GW, 화면 업로드, 시드 적재 모두 같은 수신 서비스 → tb_call / tb_media_object / tb_recording / tb_ingest_job'),
 ('목업과 실데이터','data_src 로 구분 (SEED 시연 대본 콜, MOCK 화면 예시 콜, GW/UPLOAD/LIVE 실제). 집계 뷰는 목업 기준값에 실제 AI 평가를 더함'),
 ('평가 원칙','AI 평가 결과는 시드에 넣지 않음. 시연 콜도 AI를 실행해야 tb_ai_eval 이 생김. AI 원판정은 보존하고 조정은 tb_qa_adjust 이력으로 반영'),
 ('개인정보','전사는 마스킹 후 저장(tb_utterance.text_masked), 상담사 실명은 마스킹, 고객은 가상 또는 CRM 연계 키만')]
ws.column_dimensions['A'].width=16;ws.column_dimensions['B'].width=110
for r in info:ws.append(r)
for row in ws.iter_rows():
  row[0].font=Font(bold=True)
  for c in row:c.alignment=Alignment(wrap_text=True,vertical='top')
w2=wb.create_sheet('테이블 목록');hdr(w2,['No','영역','테이블','설명','컬럼 수','PK','참조 테이블'],[5,14,26,52,8,30,40])
for i,t in enumerate(D,1):
  pk=', '.join(c['name'] for c in t['C'] if c['pk']);refs=', '.join(sorted({c['fk'].split('.')[0] for c in t['C'] if c['fk']}))
  w2.append([i,t['dom'],t['name'],t['desc'],len(t['C']),pk,refs])
fmt(w2)
w3=wb.create_sheet('테이블 정의');hdr(w3,['영역','테이블','No','컬럼','타입','PK','NULL','기본값','참조(FK)','설명'],[14,24,5,20,16,5,6,14,28,60])
for t in D:
  for i,c in enumerate(t['C'],1):
    w3.append([t['dom'],t['name'],i,c['name'],c['type'],'Y' if c['pk'] else '','Y' if c['null'] else 'N',c['default'] or '',c['fk'] or '',c['desc']])
fmt(w3);w3.auto_filter.ref=w3.dimensions
w4=wb.create_sheet('인덱스');hdr(w4,['테이블','이름','종류','컬럼'],[26,26,10,40])
for t in D:
  for n,c in t['uniq']:w4.append([t['name'],n,'UNIQUE',c])
  for n,c in t['idx']:w4.append([t['name'],n,'INDEX',c])
fmt(w4)
w5=wb.create_sheet('코드 정의');hdr(w5,['코드 컬럼','값','뜻'],[28,18,60])
CODES=[('tb_call.data_src','SEED','시연 대본 콜 (C1~C8, 녹취 mp3 포함)'),('tb_call.data_src','MOCK','화면 예시 목업 콜 (녹취/전사 없음, 표시값은 mock_meta)'),('tb_call.data_src','GW','녹취 시스템 → 연동 GW 수신'),('tb_call.data_src','UPLOAD','화면에서 녹취 파일 분석'),('tb_call.data_src','LIVE','실시간 상담'),
('tb_call.call_type','SUB / NONSUB / LIVE','청약 / 미청약 / 통화 중'),('tb_call.status','RECEIVED → STT → ANALYZED → REVIEW → CONFIRMED','처리 상태 (FAILED 실패)'),
('tb_media_object.storage_type','DB / S3 / FS','본문 저장 위치'),('tb_recording.rec_role','ORIGINAL','수신 원본'),('tb_recording.rec_role','NORM_TX / NORM_RX','스테레오 분리 8kHz/16-bit (상담사/고객)'),('tb_recording.rec_role','NORM_MONO','모노 8kHz/16-bit (화자 분리 대상)'),
('tb_ingest_job.status','RECEIVED / PROCESSING / DONE / RETRY / FAILED','수신 큐 상태 (FAILED = DLQ)'),('tb_ingest_job.priority','1 / 2 / 5','청약 / 고령자 / 일반'),('tb_ingest_job.stage','JUDGE / NORMALIZE / STT / MASK / QA / SAVE','처리 단계'),
('tb_ai_eval_check.verdict','Y / P / N / NA','충족 / 일부 / 미충족 / 해당 없음'),('tb_appeal.stage','팀장 재평가 / QA 재평가 / 승인 / 반려','재평가 단계'),('tb_kdb_case.status','CANDIDATE / APPROVED / REJECTED','사례 후보/승인/반려'),('tb_app_user.role_cd','QA / CENTER / LEADER / AGENT / PARTNER / SYSADMIN','역할')]
for r in CODES:w5.append(list(r))
fmt(w5)
w6=wb.create_sheet('화면-테이블 매핑');hdr(w6,['화면','읽기','쓰기'],[26,60,50])
MAP=[('오늘 할 일 (inbox)','v_review_queue, tb_appeal, tb_daily_coaching, tb_eval_ack','-'),('녹취 파일 분석','tb_ingest_job, tb_ingest_job_log, tb_media_object','수신 API → tb_call, tb_media_object, tb_recording, tb_ingest_job'),('배치 스케줄','tb_batch_schedule, tb_batch_schedule_hist, tb_ingest_job','tb_batch_schedule, tb_batch_schedule_hist, tb_audit_log'),
('검증 대기 / 검증 화면','v_review_queue, tb_utterance, tb_recording, tb_ai_eval, tb_ai_eval_check, tb_qa_adjust, tb_cust_profile','tb_ai_eval, tb_ai_eval_check, tb_qa_adjust, tb_qa_review, tb_call.score'),
('내 상담이력','tb_call, tb_ai_eval, tb_qa_adjust, tb_call_reason, tb_appeal, tb_eval_ack, tb_self_eval','tb_call_reason, tb_appeal, tb_eval_ack, tb_self_eval'),('재평가 요청 (팀장/QA)','tb_appeal, tb_appeal_hist, tb_self_eval','tb_appeal, tb_appeal_hist, tb_qa_adjust, tb_qa_calib'),
('상담사 스코어 / 팀 현황 / 대시보드','v_agent_qa, v_team_stat, tb_agent_stat, tb_live_alert','-'),('데일리 코칭','tb_ai_eval(전날까지), tb_qa_adjust','tb_daily_coaching'),('코칭 질의 / AI Tutor','tb_kdb_case(승인), tb_kms_doc','tb_coach_qa, tb_tutor_session'),
('우수/개선 사례','tb_ai_eval_check, tb_analysis_run(INSIGHT), tb_kdb_case','tb_kdb_case'),('세일즈톡 인사이트 / 청약 요인 / 상담사 추천','tb_ai_eval, tb_cust_profile, tb_utterance, tb_agent_stat','tb_analysis_run'),
('실시간 상담 가이드','tb_kms_doc, tb_banword, tb_utterance','tb_call(LIVE), tb_utterance, tb_live_alert, tb_api_call_log'),('보장분석','tb_customer, tb_cov_*','tb_cov_consent, tb_cov_snapshot, tb_cov_link, tb_api_call_log'),
('기준 관리 (스크립트/금지어/평가 기준)','tb_script*, tb_banword, tb_rubric*','같음 + tb_audit_log'),('녹취 전송 점검','tb_transfer','tb_transfer'),('감사 로그','tb_audit_log','모든 변경 화면')]
for r in MAP:w6.append(list(r))
fmt(w6)
wb.save(sys.argv[1]);print('ok')
