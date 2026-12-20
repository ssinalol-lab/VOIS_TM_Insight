# 단일 정의 → SQL / 명세서 / ERD 생성
# 컬럼 문법: "이름 타입 [PK] [NULL] [FK=테이블.컬럼] [DEF=값] | 설명"
D=[]
def T(name,dom,desc,cols,idx=(),uniq=()):D.append(dict(name=name,dom=dom,desc=desc,cols=[c.strip() for c in cols.strip().split('\n') if c.strip()],idx=list(idx),uniq=list(uniq)))
R='created_at timestamptz DEF=now() | 생성 일시'
U='updated_at timestamptz DEF=now() | 수정 일시'
# ---------------- 1. 조직/사용자 ----------------
T('tb_center','조직/사용자','센터 (직영/협력사)',f'''
center_id varchar(20) PK | 센터 ID (seoul, busan, partA …)
center_nm varchar(100) | 센터명
center_kind varchar(10) | DIRECT 직영 / PARTNER 협력사
rec_layout varchar(10) | 기본 녹취 방식 STEREO / MONO
phase smallint DEF=1 | 도입 단계
use_yn boolean DEF=true | 사용 여부
{R}''')
T('tb_team','조직/사용자','팀',f'''
team_id varchar(30) PK | 팀 ID (seoul-1 …)
center_id varchar(20) FK=tb_center.center_id | 소속 센터
team_nm varchar(100) | 팀명 (서울센터 1팀)
leader_user_id varchar(50) NULL | 팀장 사용자 ID
use_yn boolean DEF=true | 사용 여부
{R}''',idx=[('ix_team_center','center_id')])
T('tb_agent','조직/사용자','상담사',f'''
agent_id varchar(20) PK | 상담사 ID (A01 …)
team_id varchar(30) FK=tb_team.team_id | 소속 팀
agent_no int | 번호
display_nm varchar(50) | 화면 표시명 (상담사01)
real_nm_masked varchar(50) NULL | 실명 마스킹 (강*우)
career_yrs smallint NULL | 경력(년)
status varchar(10) DEF='ACTIVE' | ACTIVE / LEAVE / RETIRE
data_src varchar(10) DEF='REAL' | MOCK 목업 / REAL 실데이터
{R}
{U}''',idx=[('ix_agent_team','team_id')])
T('tb_app_user','조직/사용자','사용자 (SSO 계정, 역할, 조회 범위)',f'''
user_id varchar(50) PK | 사용자 ID (SSO)
user_nm varchar(50) | 이름/표시명
role_cd varchar(20) | QA / CENTER / LEADER / AGENT / PARTNER / SYSADMIN
center_id varchar(20) NULL FK=tb_center.center_id | 조회 범위 센터 (NULL=전체)
team_id varchar(30) NULL FK=tb_team.team_id | 조회 범위 팀
agent_id varchar(20) NULL FK=tb_agent.agent_id | 상담사 계정이면 상담사 ID
mfa_yn boolean DEF=true | MFA 사용
last_login_at timestamptz NULL | 마지막 로그인
use_yn boolean DEF=true | 사용 여부
{R}''',idx=[('ix_user_role','role_cd')])
# ---------------- 2. 기준 정보 ----------------
T('tb_product','기준 정보','상품',f'''
prod_cd varchar(20) PK | 상품 코드 (cancer, pa, dental, silver)
prod_nm varchar(100) | 상품명
prod_grp varchar(20) | 상품군 (암/상해/간편건강/간편)
renew_yn boolean DEF=true | 갱신형 여부
use_yn boolean DEF=true | 사용 여부
prod_fact text NULL | AI 평가 프롬프트용 상품 기준 정보 (공시 기준, V3)''')
T('tb_rubric','기준 정보','평가 기준 (버전)',f'''
rubric_id varchar(30) PK | 평가 기준 ID (SALE-v2026.12)
rubric_nm varchar(200) | 이름
call_type varchar(10) | SUB 청약 / NONSUB 미청약
version varchar(20) | 버전
status varchar(10) DEF='ACTIVE' | DRAFT / ACTIVE / RETIRED
valid_from date NULL | 적용 시작일
{R}''')
T('tb_rubric_item','기준 정보','평가 항목',f'''
rubric_id varchar(30) PK FK=tb_rubric.rubric_id | 평가 기준
item_id varchar(20) PK | 항목 ID (vrs1 …)
seq smallint | 순서
item_nm varchar(200) | 항목명
basis varchar(100) | 근거 (녹취 필수 설명 / 감독기관 가이드 …)
critical_yn boolean DEF=false | 중대 항목 여부 (미이행 시 위험 이슈)
max_pts numeric(5,1) | 배점''')
T('tb_rubric_check','기준 정보','체크 포인트',f'''
rubric_id varchar(30) PK | 평가 기준
item_id varchar(20) PK | 항목
check_id varchar(10) PK | 체크 포인트 ID (c1 …)
seq smallint | 순서
check_nm varchar(300) | 체크 포인트
pts numeric(5,1) | 배점''',)
T('tb_script','기준 정보','청약 표준 스크립트',f'''
script_id varchar(20) PK | 스크립트 ID
prod_cd varchar(20) FK=tb_product.prod_cd | 상품
script_nm varchar(200) | 이름
version varchar(20) | 버전
valid_from date NULL | 적용일
status varchar(10) | 운영 / 검토 / 폐기
src_note varchar(200) NULL | 출처 (기존 TA 이관 등)
{R}''')
T('tb_script_section','기준 정보','스크립트 구간 (VRS)',f'''
script_id varchar(20) PK FK=tb_script.script_id | 스크립트
seq smallint PK | 순서
section_nm varchar(50) | 구간 (VRS 1구간)
topic varchar(200) | 안내 주제
std_text text | 표준 문구''')
T('tb_banword','기준 정보','금지어 사전',f'''
banword_id bigserial PK | ID
word varchar(100) | 금지어/표현
category varchar(50) | 유형 (과도한 보장 안내 …)
hit_cnt int DEF=0 | 탐지 건수
status varchar(10) | 운영 / 후보 / 중지
suggest_note varchar(200) NULL | 후보 사유 (AI 제안)
{R}''',uniq=[('uq_banword','word')])
T('tb_kms_doc','기준 정보','지식(KMS) 문서',f'''
kms_id varchar(20) PK | 지식 ID (K01 …)
title varchar(200) | 제목
src_type varchar(20) | 공시 / 감독 규정 / 영업 가이드
prod_cd varchar(20) NULL FK=tb_product.prod_cd | 관련 상품
body text | 본문
engine_doc_id varchar(50) NULL | 지식추천 엔진 문서 ID
{R}''')
T('tb_setting','기준 정보','시스템 설정 (키/값)',f'''
setting_key varchar(50) PK | 설정 키 (qa.threshold, appeal.rules …)
setting_val jsonb | 값
{U}
updated_by varchar(50) NULL | 수정자''')
# ---------------- 3. 콜/녹취 ----------------
T('tb_call','콜/녹취','콜 마스터 (녹취 시스템 메타 + 처리 상태)',f'''
call_id varchar(40) PK | 콜 ID (녹취 시스템 기준, 업로드는 U…)
src_call_id varchar(60) NULL | 녹취 시스템 원본 콜 ID
data_src varchar(10) | SEED 목업 / GW 녹취 연동 / UPLOAD 파일 분석 / LIVE 실시간
agent_id varchar(20) FK=tb_agent.agent_id | 상담사
prod_cd varchar(20) NULL FK=tb_product.prod_cd | 권유 상품
call_type varchar(10) | SUB 청약 / NONSUB 미청약 / LIVE 통화 중
policy_no varchar(30) NULL | 증권/청약 번호
call_start_at timestamptz | 통화 시작
dur_sec numeric(8,2) NULL | 통화 시간(초)
cust_age smallint NULL | 고객 나이
elder_yn boolean DEF=false | 65세 이상
rec_layout varchar(10) NULL | STEREO / MONO (입력 판단 결과)
status varchar(20) DEF='RECEIVED' | RECEIVED / STT / ANALYZED / REVIEW / CONFIRMED / FAILED
score numeric(5,1) NULL | 현재 점수 (AI + 조정 반영, 캐시)
risk_nm varchar(100) NULL | 대표 위험 항목 (캐시)
mock_meta jsonb NULL | 목업 콜 표시값 (신뢰도/기한 등)
{R}
{U}''',idx=[('ix_call_agent','agent_id, call_start_at'),('ix_call_start','call_start_at'),('ix_call_status','status')],uniq=[('uq_call_src','src_call_id')])
T('tb_media_object','콜/녹취','미디어 저장소 객체 (DB / S3 / 파일 공통)',f'''
media_id uuid PK | 미디어 ID
storage_type varchar(10) | DB / S3 / FS
bucket varchar(100) NULL | S3 버킷 (S3일 때)
object_key varchar(400) | 저장 키 (calls/2026/12/19/{{call_id}}/original.mp3)
content_type varchar(50) | MIME (audio/mpeg …)
byte_size bigint | 크기
sha256 char(64) | 체크섬 (중복 판정)
fmt varchar(10) | wav / mp3 / m4a / ogg / flac / webm …
codec varchar(20) NULL | pcm_s16le / mulaw / alaw / mp3 / aac …
sample_rate int NULL | 샘플레이트
channels smallint NULL | 채널 수
duration_sec numeric(8,2) NULL | 길이(초)
retain_until date NULL | 보관 기한
{R}''',uniq=[('uq_media_sha','sha256, object_key')],idx=[('ix_media_sha','sha256')])
T('tb_media_blob','콜/녹취','DB 저장 모드의 미디어 본문 (S3 전환 시 사용 안 함)',f'''
media_id uuid PK FK=tb_media_object.media_id | 미디어 ID
data bytea | 파일 바이트''')
T('tb_recording','콜/녹취','콜별 녹취 파일 (원본/정규화)',f'''
recording_id bigserial PK | ID
call_id varchar(40) FK=tb_call.call_id | 콜
media_id uuid FK=tb_media_object.media_id | 미디어
rec_role varchar(20) | ORIGINAL 원본 / NORM_TX 상담사 8kHz / NORM_RX 고객 8kHz / NORM_MONO 모노 8kHz
judge jsonb NULL | 입력 판단 (상관도, 무음 채널, 판정 이유)
{R}''',idx=[('ix_rec_call','call_id')],uniq=[('uq_rec_role','call_id, rec_role')])
T('tb_utterance','콜/녹취','STT 발화 (마스킹 후 저장)',f'''
call_id varchar(40) PK FK=tb_call.call_id | 콜
seq int PK | 발화 순번 (0부터, AI 근거 인덱스와 같음)
speaker varchar(10) | AGENT / CUST
start_ms int NULL | 시작(ms)
end_ms int NULL | 종료(ms)
text_masked text | 발화 (개인정보 ● 마스킹)
stt_conf numeric(4,3) NULL | 인식 신뢰도
syl_rate numeric(4,2) NULL | 발화 속도 (음절/초, 12음절 이상 발화만, V3)''')
T('tb_stt_job','콜/녹취','STT 엔진 작업',f'''
stt_job_id varchar(60) PK | 엔진 job ID
call_id varchar(40) FK=tb_call.call_id | 콜
engine varchar(20) | PVO / VOICEHUB_IMPORT / BROWSER
mode varchar(10) | STEREO / MONO_DIAR
status varchar(10) | QUEUED / RUNNING / DONE / FAILED
req_at timestamptz DEF=now() | 요청
done_at timestamptz NULL | 완료
err_msg varchar(500) NULL | 오류''',idx=[('ix_stt_call','call_id')])
# ---------------- 4. 배치 수신 ----------------
T('tb_ingest_job','배치 수신','수신 큐 작업 (GW / 업로드 / 시드 공통)',f'''
job_id varchar(40) PK | 작업 ID
call_id varchar(40) FK=tb_call.call_id | 콜
channel varchar(10) | GW / UPLOAD / SEED / LIVE
priority smallint DEF=5 | 우선순위 (1 청약, 2 고령자, 5 일반)
status varchar(12) DEF='RECEIVED' | RECEIVED / PROCESSING / DONE / RETRY / HOLD(엔진 미설정 보류) / FAILED
stage varchar(20) NULL | 현재 단계 (JUDGE / NORMALIZE / STT / MASK / QA / SAVE)
retry_cnt smallint DEF=0 | 재시도 횟수
next_run_at timestamptz NULL | 다음 실행 시각
err_msg varchar(500) NULL | 오류
received_at timestamptz DEF=now() | 수신 시각
done_at timestamptz NULL | 완료 시각
elapsed_ms int NULL | 처리 시간''',idx=[('ix_job_pick','status, priority, received_at'),('ix_job_call','call_id')])
T('tb_ingest_job_log','배치 수신','작업 단계 이력',f'''
log_id bigserial PK | ID
job_id varchar(40) FK=tb_ingest_job.job_id | 작업
stage varchar(20) | 단계
level varchar(5) | ok / warn / err
msg varchar(500) | 내용
at timestamptz DEF=now() | 시각''',idx=[('ix_joblog_job','job_id')])
T('tb_batch_schedule','배치 수신','배치 스케줄 설정 (1행)',f'''
schedule_id varchar(20) PK | MAIN
active_yn boolean DEF=true | 운영/일시 정지
night_start time | 정기 배치 시작
night_end time | 정기 배치 종료
goal_time time | 완료 목표
micro_every_min smallint | 수시 처리 주기(분)
day_from time | 수시 처리 시작
day_to time | 수시 처리 종료
par_day smallint | 동시 처리 수 (상담 시간)
par_night smallint | 동시 처리 수 (야간)
prio_sub boolean DEF=true | 청약 우선
prio_elder boolean DEF=true | 고령자 우선
retry_max smallint DEF=3 | 재시도 횟수
retry_gap_min smallint DEF=10 | 재시도 간격(분)
holiday_mode varchar(10) DEF='PROCESS' | PROCESS / SKIP
{U}
updated_by varchar(50) NULL | 수정자''')
T('tb_batch_schedule_hist','배치 수신','배치 스케줄 변경 이력',f'''
hist_id bigserial PK | ID
schedule_id varchar(20) FK=tb_batch_schedule.schedule_id | 스케줄
diff text | 변경 내용 (전 → 후)
reason varchar(300) | 변경 사유
changed_by varchar(50) | 변경자
changed_at timestamptz DEF=now() | 변경 시각''')
T('tb_transfer','배치 수신','녹취 전송 점검 (일자/센터별 건수 대조)',f'''
xfer_dt date PK | 일자
center_id varchar(20) PK FK=tb_center.center_id | 센터
sent_cnt int | 녹취 시스템 전송 건수
recv_cnt int | 수신 건수
missing_cnt int | 누락 건수
status varchar(10) | OK / MISSING / RESENT''')
# ---------------- 5. AI 평가/QA ----------------
T('tb_ai_eval','AI 평가/QA','AI 평가 결과 (콜별 최신 1건, 원판정 보존)',f'''
call_id varchar(40) PK FK=tb_call.call_id | 콜
rubric_id varchar(30) FK=tb_rubric.rubric_id | 평가 기준
engine varchar(20) | CLAUDE / SLLM / PVO_QA
model varchar(60) NULL | 모델명
ai_total numeric(5,1) | AI 원점수
conf smallint | 전체 신뢰도 (0~100)
summary text NULL | 요약
outcome varchar(20) NULL | 결과 (청약/보류/거절)
reason text NULL | 결정 요인
speech_rate numeric(4,2) NULL | 측정 말 속도 (음절/초)
fut_kind varchar(10) NULL | 예측 종류 (유지/계약)
fut_level varchar(5) NULL | high / mid / low
fut_why text NULL | 예측 근거
pii jsonb NULL | 추가 마스킹 대상
raw jsonb | 엔진 원응답 전체
evaluated_at timestamptz DEF=now() | 평가 시각''')
T('tb_ai_eval_check','AI 평가/QA','체크 포인트별 AI 판정',f'''
call_id varchar(40) PK FK=tb_ai_eval.call_id | 콜
item_id varchar(20) PK | 항목
check_id varchar(10) PK | 체크 포인트
verdict varchar(2) | Y / P / N / NA
got_pts numeric(5,1) | 획득 점수
evidence int[] NULL | 근거 발화 seq
note text NULL | 판정 사유
item_conf smallint NULL | 항목 신뢰도''')
T('tb_qa_adjust','AI 평가/QA','평가자 조정 (체크 포인트 단위, 이력)',f'''
adjust_id bigserial PK | ID
call_id varchar(40) FK=tb_call.call_id | 콜
item_id varchar(20) | 항목
check_id varchar(10) | 체크 포인트
from_verdict varchar(2) | 조정 전
to_verdict varchar(2) | 조정 후
reason varchar(500) | 수정 사유 (필수)
src varchar(20) | REVIEW 검증 / APPEAL 재평가 / QA2 2차
appeal_id varchar(30) NULL | 관련 재평가 요청
adjusted_by varchar(50) | 조정자
adjusted_at timestamptz DEF=now() | 시각
current_yn boolean DEF=true | 현재 유효 여부''',idx=[('ix_adj_call','call_id, item_id, check_id')])
T('tb_qa_review','AI 평가/QA','검증 확정',f'''
call_id varchar(40) PK FK=tb_call.call_id | 콜
result varchar(10) | CONFIRM 확정 / RISK 위험 조치
memo text NULL | 의견
reviewed_by varchar(50) | 검증자
reviewed_at timestamptz DEF=now() | 시각''')
T('tb_cust_profile','AI 평가/QA','AI 추출 고객 프로필/답변',f'''
call_id varchar(40) PK FK=tb_call.call_id | 콜
persona text NULL | 페르소나
interest text[] NULL | 관심사
pain text[] NULL | 페인포인트
objection text[] NULL | 거절/우려
drop_seq int NULL | 망설임 발화
answers jsonb NULL | 고객 답변 (상품/보험료/고지/동의)
crm_input jsonb NULL | 청약 전산 입력값
mismatch jsonb NULL | 입력값 불일치 (규칙 비교)''')
T('tb_call_reason','AI 평가/QA','AI 낮은 이유/고객 감정 분석',f'''
call_id varchar(40) PK FK=tb_call.call_id | 콜
summary text | 요약
reasons jsonb | 낮은 이유 [{{title, why, ev[], better}}]
emotion jsonb | 감정 흐름/원인/전환점
analyzed_at timestamptz DEF=now() | 시각''')
T('tb_qa_calib','AI 평가/QA','AI 평가 기준 보정 과제 (이의 통계 기반)',f'''
calib_id bigserial PK | ID
rubric_id varchar(30) FK=tb_rubric.rubric_id | 평가 기준
item_id varchar(20) | 항목
accept_rate numeric(5,1) | 이의 반영률(%)
memo text NULL | 보정 내용
status varchar(10) | OPEN / DONE
created_by varchar(50) | 등록자
{R}''')
# ---------------- 6. 이의/재평가 ----------------
T('tb_appeal','이의/재평가','재평가 요청 (체크 포인트 단위)',f'''
appeal_id varchar(30) PK | 요청 번호
call_id varchar(40) FK=tb_call.call_id | 콜
agent_id varchar(20) FK=tb_agent.agent_id | 요청 상담사
item_id varchar(20) | 항목
check_id varchar(10) | 체크 포인트
ai_verdict varchar(2) | AI 판정
want_verdict varchar(2) | 요청 판정
reason text | 이의 사유
evidence int[] NULL | 근거 발화
stage varchar(20) | 팀장 재평가 / QA 재평가 / 승인 / 반려
due_at timestamptz NULL | 처리 기한
lead_verdict varchar(2) NULL | 팀장 판정
lead_memo text NULL | 팀장 의견
lead_by varchar(50) NULL | 팀장
lead_at timestamptz NULL | 팀장 처리 시각
lv2_reason text NULL | 2차 재평가 사유
qa_memo text NULL | QA 의견
qa_by varchar(50) NULL | QA 담당
final_yn boolean DEF=false | 최종 여부
{R}''',idx=[('ix_appeal_call','call_id'),('ix_appeal_stage','stage')])
T('tb_appeal_hist','이의/재평가','재평가 처리 이력',f'''
hist_id bigserial PK | ID
appeal_id varchar(30) FK=tb_appeal.appeal_id | 요청
action varchar(30) | 요청 / 팀장 반영 / 팀장 유지 / 2차 요청 / QA 반영 / QA 유지
memo text NULL | 의견
acted_by varchar(50) | 처리자
acted_at timestamptz DEF=now() | 시각''')
T('tb_eval_ack','이의/재평가','평가 확인 (이의 없음 / 7일 자동 확인)',f'''
call_id varchar(40) PK FK=tb_call.call_id | 콜
agent_id varchar(20) FK=tb_agent.agent_id | 상담사
ack_type varchar(10) | MANUAL / AUTO
acked_at timestamptz DEF=now() | 시각''')
T('tb_self_eval','이의/재평가','상담사 셀프 평가 (점수 미반영)',f'''
call_id varchar(40) PK FK=tb_call.call_id | 콜
agent_id varchar(20) PK FK=tb_agent.agent_id | 상담사
verdicts jsonb | 체크 포인트별 셀프 판정
memo text NULL | 메모
{R}''')
# ---------------- 7. 코칭 ----------------
T('tb_daily_coaching','코칭','데일리 코칭 (상담사별 전날까지 AI 평가 기반)',f'''
agent_id varchar(20) PK FK=tb_agent.agent_id | 상담사
coach_dt date PK | 코칭 일자
basis jsonb | 근거 (사용한 콜/항목 집계)
content jsonb | AI 코칭 내용
ack_at timestamptz NULL | 상담사 확인
{R}''')
T('tb_coaching','코칭','팀장 코칭 기록/피드백',f'''
coaching_id bigserial PK | ID
agent_id varchar(20) FK=tb_agent.agent_id | 상담사
call_id varchar(40) NULL FK=tb_call.call_id | 관련 콜
kind varchar(20) | COACH 코칭 / FEEDBACK 피드백 / AFTERCARE 사후 관리
content text | 내용
status varchar(10) | OPEN / DONE
created_by varchar(50) | 작성자
{R}''',idx=[('ix_coach_agent','agent_id')])
T('tb_coach_qa','코칭','코칭 질의 (AI 답변)',f'''
qa_id bigserial PK | ID
user_id varchar(50) | 질문자
question text | 질문
answer jsonb | AI 답변 (근거 콜/발화, KMS)
{R}''')
T('tb_kdb_case','코칭','우수/개선 사례 (Knowledge DB)',f'''
case_id varchar(60) PK | 사례 ID
kind varchar(10) | GOOD 우수 / BAD 개선
src varchar(30) | AI 평가 / 세일즈톡 인사이트
call_id varchar(40) FK=tb_call.call_id | 콜
utt_seq int | 대표 발화
title varchar(200) | 제목
why text | 이유
tip text NULL | 응대 요령
status varchar(10) | CANDIDATE / APPROVED / REJECTED
decided_by varchar(50) NULL | 승인/반려자
decide_memo text NULL | 사유
{R}''')
T('tb_tutor_session','코칭','AI Tutor 롤플레이',f'''
session_id varchar(40) PK | 세션 ID
agent_id varchar(20) FK=tb_agent.agent_id | 상담사
scenario jsonb | AI 생성 시나리오
mode varchar(10) | TEXT / VOICE
tts_persona jsonb NULL | 고객 음성 페르소나
turns jsonb | 대화와 턴별 평가
score numeric(5,1) NULL | 최종 점수
{R}''')
# ---------------- 8. 분석 ----------------
T('tb_agent_stat','분석','상담사 성과 기준값 (목업/기간계 집계)',f'''
agent_id varchar(20) PK FK=tb_agent.agent_id | 상담사
stat_month char(7) PK | 기준 월 (2026-12)
conv_rate numeric(5,2) | 청약 전환율(%)
qa_base numeric(5,2) | QA 평균 (기존 평가)
qa_base_n int | QA 평가 건수 (목업은 20 가정)
wd_rate numeric(5,2) NULL | 철회율
keep_rate numeric(5,2) NULL | 유지율 (13회차)
later_rate numeric(5,2) NULL | 미청약 후속 계약율
eff_score numeric(5,2) NULL | 효율지표
data_src varchar(10) | MOCK / REAL''')
T('tb_analysis_run','분석','AI 분석 실행 결과 (인사이트/요인/추천)',f'''
run_id bigserial PK | ID
kind varchar(20) | INSIGHT / FACTOR / RECOMMEND
scope jsonb NULL | 대상 (센터/팀/콜 목록)
result jsonb | AI 결과
engine varchar(20) | CLAUDE / SLLM
run_by varchar(50) | 실행자
{R}''',idx=[('ix_run_kind','kind, created_at')])
# ---------------- 9. 실시간 ----------------
T('tb_live_alert','실시간','실시간 감독자 알림',f'''
alert_id varchar(40) PK | ID
call_id varchar(40) FK=tb_call.call_id | 콜
kind varchar(20) | BANWORD / AI_WARN / NEG_EMOTION
msg text | 내용
utt_seq int NULL | 발화
status varchar(10) DEF='OPEN' | OPEN / ACK
{R}''')
# ---------------- 10. 보장분석 ----------------
T('tb_customer','보장분석','고객 (가상, 실제는 CRM 연계 키만)',f'''
cust_id varchar(20) PK | 고객 ID
cust_label varchar(100) | 표시명 (40세 남성 / 직장인)
age smallint | 나이
sex char(1) | M / F''')
T('tb_cov_consent','보장분석','보장분석 조회 동의',f'''
consent_id bigserial PK | ID
cust_id varchar(20) FK=tb_customer.cust_id | 고객
scope varchar(100) | 동의 범위
agreed_at timestamptz DEF=now() | 동의 시각
expire_at timestamptz NULL | 만료''')
T('tb_cov_snapshot','보장분석','보장 조회 결과 (표준 담보 코드로 정리)',f'''
snap_id bigserial PK | ID
cust_id varchar(20) FK=tb_customer.cust_id | 고객
contracts jsonb | 보유 계약/담보
gaps jsonb | 공백 계산
ai_result jsonb NULL | AI 설명/제안
{R}''')
T('tb_cov_link','보장분석','셀프 보장분석 URL',f'''
link_id varchar(40) PK | 토큰
cust_id varchar(20) FK=tb_customer.cust_id | 고객
expire_at timestamptz | 만료 (7일)
views jsonb NULL | 열람 이력
{R}''')
# ---------------- 11. 공통 ----------------
T('tb_api_call_log','공통','외부 엔진/시스템 호출 로그 (STT/TTS/LLM/보장분석)',f'''
log_id bigserial PK | ID
target varchar(20) | STT / TTS / LLM / KMS / COV / CRM
endpoint varchar(200) | 경로
call_id varchar(40) NULL | 관련 콜
status_code int NULL | 응답 코드
elapsed_ms int NULL | 소요
req_summary jsonb NULL | 요청 요약 (개인정보 제외)
err_msg varchar(500) NULL | 오류
{R}''',idx=[('ix_api_target','target, created_at')])
T('tb_llm_compare','공통','LLM 엔진 비교 실행 (V4, AI 평가 결과는 바꾸지 않음)',f'''
run_id varchar(40) PK | 실행 ID
engine_a varchar(60) | 엔진 A (이름 + 모델)
engine_b varchar(60) | 엔진 B
split_a boolean DEF=false | A 항목별 분할 호출
split_b boolean DEF=false | B 항목별 분할 호출
call_ids text[] | 비교 콜
status varchar(10) DEF='RUNNING' | RUNNING / DONE / FAILED
summary jsonb NULL | 판정 일치율, 중대 항목 일치율, 점수 차이, 확정 판정 대비 일치율
detail jsonb NULL | 콜별 점수/다른 판정
created_by varchar(50) NULL | 실행자
created_at timestamptz DEF=now() | 실행 시각
done_at timestamptz NULL | 완료 시각''')
T('tb_audit_log','공통','감사 로그',f'''
audit_id bigserial PK | ID
at timestamptz DEF=now() | 시각
user_id varchar(50) | 사용자
role_cd varchar(20) NULL | 역할
action varchar(100) | 행위
target varchar(300) NULL | 대상
ip varchar(45) NULL | 접속 IP''',idx=[('ix_audit_at','at')])
