-- VOIS# TM Insight DB 스키마 v2 (PostgreSQL 15+)
-- 생성: gen.py (schema_def.py 단일 정의)

CREATE TABLE tb_center (
  center_id varchar(20) NOT NULL,
  center_nm varchar(100) NOT NULL,
  center_kind varchar(10) NOT NULL,
  rec_layout varchar(10) NOT NULL,
  phase smallint NOT NULL DEFAULT 1,
  use_yn boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_center PRIMARY KEY (center_id)
);
COMMENT ON TABLE tb_center IS '센터 (직영/협력사)';
COMMENT ON COLUMN tb_center.center_id IS '센터 ID (seoul, busan, partA …)';
COMMENT ON COLUMN tb_center.center_nm IS '센터명';
COMMENT ON COLUMN tb_center.center_kind IS 'DIRECT 직영 / PARTNER 협력사';
COMMENT ON COLUMN tb_center.rec_layout IS '기본 녹취 방식 STEREO / MONO';
COMMENT ON COLUMN tb_center.phase IS '도입 단계';
COMMENT ON COLUMN tb_center.use_yn IS '사용 여부';
COMMENT ON COLUMN tb_center.created_at IS '생성 일시';

CREATE TABLE tb_team (
  team_id varchar(30) NOT NULL,
  center_id varchar(20) NOT NULL,
  team_nm varchar(100) NOT NULL,
  leader_user_id varchar(50),
  use_yn boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_team PRIMARY KEY (team_id),
  CONSTRAINT fk_team_center_id FOREIGN KEY (center_id) REFERENCES tb_center(center_id)
);
CREATE INDEX ix_team_center ON tb_team (center_id);
COMMENT ON TABLE tb_team IS '팀';
COMMENT ON COLUMN tb_team.team_id IS '팀 ID (seoul-1 …)';
COMMENT ON COLUMN tb_team.center_id IS '소속 센터';
COMMENT ON COLUMN tb_team.team_nm IS '팀명 (서울센터 1팀)';
COMMENT ON COLUMN tb_team.leader_user_id IS '팀장 사용자 ID';
COMMENT ON COLUMN tb_team.use_yn IS '사용 여부';
COMMENT ON COLUMN tb_team.created_at IS '생성 일시';

CREATE TABLE tb_agent (
  agent_id varchar(20) NOT NULL,
  team_id varchar(30) NOT NULL,
  agent_no int NOT NULL,
  display_nm varchar(50) NOT NULL,
  real_nm_masked varchar(50),
  career_yrs smallint,
  status varchar(10) NOT NULL DEFAULT 'ACTIVE',
  data_src varchar(10) NOT NULL DEFAULT 'REAL',
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_agent PRIMARY KEY (agent_id),
  CONSTRAINT fk_agent_team_id FOREIGN KEY (team_id) REFERENCES tb_team(team_id)
);
CREATE INDEX ix_agent_team ON tb_agent (team_id);
COMMENT ON TABLE tb_agent IS '상담사';
COMMENT ON COLUMN tb_agent.agent_id IS '상담사 ID (A01 …)';
COMMENT ON COLUMN tb_agent.team_id IS '소속 팀';
COMMENT ON COLUMN tb_agent.agent_no IS '번호';
COMMENT ON COLUMN tb_agent.display_nm IS '화면 표시명 (상담사01)';
COMMENT ON COLUMN tb_agent.real_nm_masked IS '실명 마스킹 (강*우)';
COMMENT ON COLUMN tb_agent.career_yrs IS '경력(년)';
COMMENT ON COLUMN tb_agent.status IS 'ACTIVE / LEAVE / RETIRE';
COMMENT ON COLUMN tb_agent.data_src IS 'MOCK 목업 / REAL 실데이터';
COMMENT ON COLUMN tb_agent.created_at IS '생성 일시';
COMMENT ON COLUMN tb_agent.updated_at IS '수정 일시';

CREATE TABLE tb_app_user (
  user_id varchar(50) NOT NULL,
  user_nm varchar(50) NOT NULL,
  role_cd varchar(20) NOT NULL,
  center_id varchar(20),
  team_id varchar(30),
  agent_id varchar(20),
  mfa_yn boolean NOT NULL DEFAULT true,
  last_login_at timestamptz,
  use_yn boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_app_user PRIMARY KEY (user_id),
  CONSTRAINT fk_app_user_center_id FOREIGN KEY (center_id) REFERENCES tb_center(center_id),
  CONSTRAINT fk_app_user_team_id FOREIGN KEY (team_id) REFERENCES tb_team(team_id),
  CONSTRAINT fk_app_user_agent_id FOREIGN KEY (agent_id) REFERENCES tb_agent(agent_id)
);
CREATE INDEX ix_user_role ON tb_app_user (role_cd);
COMMENT ON TABLE tb_app_user IS '사용자 (SSO 계정, 역할, 조회 범위)';
COMMENT ON COLUMN tb_app_user.user_id IS '사용자 ID (SSO)';
COMMENT ON COLUMN tb_app_user.user_nm IS '이름/표시명';
COMMENT ON COLUMN tb_app_user.role_cd IS 'QA / CENTER / LEADER / AGENT / PARTNER / SYSADMIN';
COMMENT ON COLUMN tb_app_user.center_id IS '조회 범위 센터 (NULL=전체)';
COMMENT ON COLUMN tb_app_user.team_id IS '조회 범위 팀';
COMMENT ON COLUMN tb_app_user.agent_id IS '상담사 계정이면 상담사 ID';
COMMENT ON COLUMN tb_app_user.mfa_yn IS 'MFA 사용';
COMMENT ON COLUMN tb_app_user.last_login_at IS '마지막 로그인';
COMMENT ON COLUMN tb_app_user.use_yn IS '사용 여부';
COMMENT ON COLUMN tb_app_user.created_at IS '생성 일시';

CREATE TABLE tb_product (
  prod_cd varchar(20) NOT NULL,
  prod_nm varchar(100) NOT NULL,
  prod_grp varchar(20) NOT NULL,
  renew_yn boolean NOT NULL DEFAULT true,
  use_yn boolean NOT NULL DEFAULT true,
  CONSTRAINT pk_product PRIMARY KEY (prod_cd)
);
COMMENT ON TABLE tb_product IS '상품';
COMMENT ON COLUMN tb_product.prod_cd IS '상품 코드 (cancer, pa, dental, silver)';
COMMENT ON COLUMN tb_product.prod_nm IS '상품명';
COMMENT ON COLUMN tb_product.prod_grp IS '상품군 (암/상해/간편건강/간편)';
COMMENT ON COLUMN tb_product.renew_yn IS '갱신형 여부';
COMMENT ON COLUMN tb_product.use_yn IS '사용 여부';

CREATE TABLE tb_rubric (
  rubric_id varchar(30) NOT NULL,
  rubric_nm varchar(200) NOT NULL,
  call_type varchar(10) NOT NULL,
  version varchar(20) NOT NULL,
  status varchar(10) NOT NULL DEFAULT 'ACTIVE',
  valid_from date,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_rubric PRIMARY KEY (rubric_id)
);
COMMENT ON TABLE tb_rubric IS '평가 기준 (버전)';
COMMENT ON COLUMN tb_rubric.rubric_id IS '평가 기준 ID (SALE-v2026.12)';
COMMENT ON COLUMN tb_rubric.rubric_nm IS '이름';
COMMENT ON COLUMN tb_rubric.call_type IS 'SUB 청약 / NONSUB 미청약';
COMMENT ON COLUMN tb_rubric.version IS '버전';
COMMENT ON COLUMN tb_rubric.status IS 'DRAFT / ACTIVE / RETIRED';
COMMENT ON COLUMN tb_rubric.valid_from IS '적용 시작일';
COMMENT ON COLUMN tb_rubric.created_at IS '생성 일시';

CREATE TABLE tb_rubric_item (
  rubric_id varchar(30) NOT NULL,
  item_id varchar(20) NOT NULL,
  seq smallint NOT NULL,
  item_nm varchar(200) NOT NULL,
  basis varchar(100) NOT NULL,
  critical_yn boolean NOT NULL DEFAULT false,
  max_pts numeric(5,1) NOT NULL,
  CONSTRAINT pk_rubric_item PRIMARY KEY (rubric_id, item_id),
  CONSTRAINT fk_rubric_item_rubric_id FOREIGN KEY (rubric_id) REFERENCES tb_rubric(rubric_id) ON DELETE CASCADE
);
COMMENT ON TABLE tb_rubric_item IS '평가 항목';
COMMENT ON COLUMN tb_rubric_item.rubric_id IS '평가 기준';
COMMENT ON COLUMN tb_rubric_item.item_id IS '항목 ID (vrs1 …)';
COMMENT ON COLUMN tb_rubric_item.seq IS '순서';
COMMENT ON COLUMN tb_rubric_item.item_nm IS '항목명';
COMMENT ON COLUMN tb_rubric_item.basis IS '근거 (녹취 필수 설명 / 감독기관 가이드 …)';
COMMENT ON COLUMN tb_rubric_item.critical_yn IS '중대 항목 여부 (미이행 시 위험 이슈)';
COMMENT ON COLUMN tb_rubric_item.max_pts IS '배점';

CREATE TABLE tb_rubric_check (
  rubric_id varchar(30) NOT NULL,
  item_id varchar(20) NOT NULL,
  check_id varchar(10) NOT NULL,
  seq smallint NOT NULL,
  check_nm varchar(300) NOT NULL,
  pts numeric(5,1) NOT NULL,
  CONSTRAINT pk_rubric_check PRIMARY KEY (rubric_id, item_id, check_id),
  CONSTRAINT fk_rubric_check_x0 FOREIGN KEY (rubric_id, item_id) REFERENCES tb_rubric_item(rubric_id, item_id)
);
COMMENT ON TABLE tb_rubric_check IS '체크 포인트';
COMMENT ON COLUMN tb_rubric_check.rubric_id IS '평가 기준';
COMMENT ON COLUMN tb_rubric_check.item_id IS '항목';
COMMENT ON COLUMN tb_rubric_check.check_id IS '체크 포인트 ID (c1 …)';
COMMENT ON COLUMN tb_rubric_check.seq IS '순서';
COMMENT ON COLUMN tb_rubric_check.check_nm IS '체크 포인트';
COMMENT ON COLUMN tb_rubric_check.pts IS '배점';

CREATE TABLE tb_script (
  script_id varchar(20) NOT NULL,
  prod_cd varchar(20) NOT NULL,
  script_nm varchar(200) NOT NULL,
  version varchar(20) NOT NULL,
  valid_from date,
  status varchar(10) NOT NULL,
  src_note varchar(200),
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_script PRIMARY KEY (script_id),
  CONSTRAINT fk_script_prod_cd FOREIGN KEY (prod_cd) REFERENCES tb_product(prod_cd)
);
COMMENT ON TABLE tb_script IS '청약 표준 스크립트';
COMMENT ON COLUMN tb_script.script_id IS '스크립트 ID';
COMMENT ON COLUMN tb_script.prod_cd IS '상품';
COMMENT ON COLUMN tb_script.script_nm IS '이름';
COMMENT ON COLUMN tb_script.version IS '버전';
COMMENT ON COLUMN tb_script.valid_from IS '적용일';
COMMENT ON COLUMN tb_script.status IS '운영 / 검토 / 폐기';
COMMENT ON COLUMN tb_script.src_note IS '출처 (기존 TA 이관 등)';
COMMENT ON COLUMN tb_script.created_at IS '생성 일시';

CREATE TABLE tb_script_section (
  script_id varchar(20) NOT NULL,
  seq smallint NOT NULL,
  section_nm varchar(50) NOT NULL,
  topic varchar(200) NOT NULL,
  std_text text NOT NULL,
  CONSTRAINT pk_script_section PRIMARY KEY (script_id, seq),
  CONSTRAINT fk_script_section_script_id FOREIGN KEY (script_id) REFERENCES tb_script(script_id) ON DELETE CASCADE
);
COMMENT ON TABLE tb_script_section IS '스크립트 구간 (VRS)';
COMMENT ON COLUMN tb_script_section.script_id IS '스크립트';
COMMENT ON COLUMN tb_script_section.seq IS '순서';
COMMENT ON COLUMN tb_script_section.section_nm IS '구간 (VRS 1구간)';
COMMENT ON COLUMN tb_script_section.topic IS '안내 주제';
COMMENT ON COLUMN tb_script_section.std_text IS '표준 문구';

CREATE TABLE tb_banword (
  banword_id bigserial,
  word varchar(100) NOT NULL,
  category varchar(50) NOT NULL,
  hit_cnt int NOT NULL DEFAULT 0,
  status varchar(10) NOT NULL,
  suggest_note varchar(200),
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_banword PRIMARY KEY (banword_id),
  CONSTRAINT uq_banword UNIQUE (word)
);
COMMENT ON TABLE tb_banword IS '금지어 사전';
COMMENT ON COLUMN tb_banword.banword_id IS 'ID';
COMMENT ON COLUMN tb_banword.word IS '금지어/표현';
COMMENT ON COLUMN tb_banword.category IS '유형 (과도한 보장 안내 …)';
COMMENT ON COLUMN tb_banword.hit_cnt IS '탐지 건수';
COMMENT ON COLUMN tb_banword.status IS '운영 / 후보 / 중지';
COMMENT ON COLUMN tb_banword.suggest_note IS '후보 사유 (AI 제안)';
COMMENT ON COLUMN tb_banword.created_at IS '생성 일시';

CREATE TABLE tb_kms_doc (
  kms_id varchar(20) NOT NULL,
  title varchar(200) NOT NULL,
  src_type varchar(20) NOT NULL,
  prod_cd varchar(20),
  body text NOT NULL,
  engine_doc_id varchar(50),
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_kms_doc PRIMARY KEY (kms_id),
  CONSTRAINT fk_kms_doc_prod_cd FOREIGN KEY (prod_cd) REFERENCES tb_product(prod_cd)
);
COMMENT ON TABLE tb_kms_doc IS '지식(KMS) 문서';
COMMENT ON COLUMN tb_kms_doc.kms_id IS '지식 ID (K01 …)';
COMMENT ON COLUMN tb_kms_doc.title IS '제목';
COMMENT ON COLUMN tb_kms_doc.src_type IS '공시 / 감독 규정 / 영업 가이드';
COMMENT ON COLUMN tb_kms_doc.prod_cd IS '관련 상품';
COMMENT ON COLUMN tb_kms_doc.body IS '본문';
COMMENT ON COLUMN tb_kms_doc.engine_doc_id IS '지식추천 엔진 문서 ID';
COMMENT ON COLUMN tb_kms_doc.created_at IS '생성 일시';

CREATE TABLE tb_setting (
  setting_key varchar(50) NOT NULL,
  setting_val jsonb NOT NULL,
  updated_at timestamptz NOT NULL DEFAULT now(),
  updated_by varchar(50),
  CONSTRAINT pk_setting PRIMARY KEY (setting_key)
);
COMMENT ON TABLE tb_setting IS '시스템 설정 (키/값)';
COMMENT ON COLUMN tb_setting.setting_key IS '설정 키 (qa.threshold, appeal.rules …)';
COMMENT ON COLUMN tb_setting.setting_val IS '값';
COMMENT ON COLUMN tb_setting.updated_at IS '수정 일시';
COMMENT ON COLUMN tb_setting.updated_by IS '수정자';

CREATE TABLE tb_call (
  call_id varchar(40) NOT NULL,
  src_call_id varchar(60),
  data_src varchar(10) NOT NULL,
  agent_id varchar(20) NOT NULL,
  prod_cd varchar(20),
  call_type varchar(10) NOT NULL,
  policy_no varchar(30),
  call_start_at timestamptz NOT NULL,
  dur_sec numeric(8,2),
  cust_age smallint,
  elder_yn boolean NOT NULL DEFAULT false,
  rec_layout varchar(10),
  status varchar(20) NOT NULL DEFAULT 'RECEIVED',
  score numeric(5,1),
  risk_nm varchar(100),
  mock_meta jsonb,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_call PRIMARY KEY (call_id),
  CONSTRAINT fk_call_agent_id FOREIGN KEY (agent_id) REFERENCES tb_agent(agent_id),
  CONSTRAINT fk_call_prod_cd FOREIGN KEY (prod_cd) REFERENCES tb_product(prod_cd),
  CONSTRAINT uq_call_src UNIQUE (src_call_id)
);
CREATE INDEX ix_call_agent ON tb_call (agent_id, call_start_at);
CREATE INDEX ix_call_start ON tb_call (call_start_at);
CREATE INDEX ix_call_status ON tb_call (status);
COMMENT ON TABLE tb_call IS '콜 마스터 (녹취 시스템 메타 + 처리 상태)';
COMMENT ON COLUMN tb_call.call_id IS '콜 ID (녹취 시스템 기준, 업로드는 U…)';
COMMENT ON COLUMN tb_call.src_call_id IS '녹취 시스템 원본 콜 ID';
COMMENT ON COLUMN tb_call.data_src IS 'SEED 목업 / GW 녹취 연동 / UPLOAD 파일 분석 / LIVE 실시간';
COMMENT ON COLUMN tb_call.agent_id IS '상담사';
COMMENT ON COLUMN tb_call.prod_cd IS '권유 상품';
COMMENT ON COLUMN tb_call.call_type IS 'SUB 청약 / NONSUB 미청약 / LIVE 통화 중';
COMMENT ON COLUMN tb_call.policy_no IS '증권/청약 번호';
COMMENT ON COLUMN tb_call.call_start_at IS '통화 시작';
COMMENT ON COLUMN tb_call.dur_sec IS '통화 시간(초)';
COMMENT ON COLUMN tb_call.cust_age IS '고객 나이';
COMMENT ON COLUMN tb_call.elder_yn IS '65세 이상';
COMMENT ON COLUMN tb_call.rec_layout IS 'STEREO / MONO (입력 판단 결과)';
COMMENT ON COLUMN tb_call.status IS 'RECEIVED / STT / ANALYZED / REVIEW / CONFIRMED / FAILED';
COMMENT ON COLUMN tb_call.score IS '현재 점수 (AI + 조정 반영, 캐시)';
COMMENT ON COLUMN tb_call.risk_nm IS '대표 위험 항목 (캐시)';
COMMENT ON COLUMN tb_call.mock_meta IS '목업 콜 표시값 (신뢰도/기한 등)';
COMMENT ON COLUMN tb_call.created_at IS '생성 일시';
COMMENT ON COLUMN tb_call.updated_at IS '수정 일시';

CREATE TABLE tb_media_object (
  media_id uuid NOT NULL,
  storage_type varchar(10) NOT NULL,
  bucket varchar(100),
  object_key varchar(400) NOT NULL,
  content_type varchar(50) NOT NULL,
  byte_size bigint NOT NULL,
  sha256 char(64) NOT NULL,
  fmt varchar(10) NOT NULL,
  codec varchar(20),
  sample_rate int,
  channels smallint,
  duration_sec numeric(8,2),
  retain_until date,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_media_object PRIMARY KEY (media_id),
  CONSTRAINT uq_media_sha UNIQUE (sha256, object_key)
);
CREATE INDEX ix_media_sha ON tb_media_object (sha256);
COMMENT ON TABLE tb_media_object IS '미디어 저장소 객체 (DB / S3 / 파일 공통)';
COMMENT ON COLUMN tb_media_object.media_id IS '미디어 ID';
COMMENT ON COLUMN tb_media_object.storage_type IS 'DB / S3 / FS';
COMMENT ON COLUMN tb_media_object.bucket IS 'S3 버킷 (S3일 때)';
COMMENT ON COLUMN tb_media_object.object_key IS '저장 키 (calls/2026/12/19/{call_id}/original.mp3)';
COMMENT ON COLUMN tb_media_object.content_type IS 'MIME (audio/mpeg …)';
COMMENT ON COLUMN tb_media_object.byte_size IS '크기';
COMMENT ON COLUMN tb_media_object.sha256 IS '체크섬 (중복 판정)';
COMMENT ON COLUMN tb_media_object.fmt IS 'wav / mp3 / m4a / ogg / flac / webm …';
COMMENT ON COLUMN tb_media_object.codec IS 'pcm_s16le / mulaw / alaw / mp3 / aac …';
COMMENT ON COLUMN tb_media_object.sample_rate IS '샘플레이트';
COMMENT ON COLUMN tb_media_object.channels IS '채널 수';
COMMENT ON COLUMN tb_media_object.duration_sec IS '길이(초)';
COMMENT ON COLUMN tb_media_object.retain_until IS '보관 기한';
COMMENT ON COLUMN tb_media_object.created_at IS '생성 일시';

CREATE TABLE tb_media_blob (
  media_id uuid NOT NULL,
  data bytea NOT NULL,
  CONSTRAINT pk_media_blob PRIMARY KEY (media_id),
  CONSTRAINT fk_media_blob_media_id FOREIGN KEY (media_id) REFERENCES tb_media_object(media_id) ON DELETE CASCADE
);
COMMENT ON TABLE tb_media_blob IS 'DB 저장 모드의 미디어 본문 (S3 전환 시 사용 안 함)';
COMMENT ON COLUMN tb_media_blob.media_id IS '미디어 ID';
COMMENT ON COLUMN tb_media_blob.data IS '파일 바이트';

CREATE TABLE tb_recording (
  recording_id bigserial,
  call_id varchar(40) NOT NULL,
  media_id uuid NOT NULL,
  rec_role varchar(20) NOT NULL,
  judge jsonb,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_recording PRIMARY KEY (recording_id),
  CONSTRAINT fk_recording_call_id FOREIGN KEY (call_id) REFERENCES tb_call(call_id),
  CONSTRAINT fk_recording_media_id FOREIGN KEY (media_id) REFERENCES tb_media_object(media_id),
  CONSTRAINT uq_rec_role UNIQUE (call_id, rec_role)
);
CREATE INDEX ix_rec_call ON tb_recording (call_id);
COMMENT ON TABLE tb_recording IS '콜별 녹취 파일 (원본/정규화)';
COMMENT ON COLUMN tb_recording.recording_id IS 'ID';
COMMENT ON COLUMN tb_recording.call_id IS '콜';
COMMENT ON COLUMN tb_recording.media_id IS '미디어';
COMMENT ON COLUMN tb_recording.rec_role IS 'ORIGINAL 원본 / NORM_TX 상담사 8kHz / NORM_RX 고객 8kHz / NORM_MONO 모노 8kHz';
COMMENT ON COLUMN tb_recording.judge IS '입력 판단 (상관도, 무음 채널, 판정 이유)';
COMMENT ON COLUMN tb_recording.created_at IS '생성 일시';

CREATE TABLE tb_utterance (
  call_id varchar(40) NOT NULL,
  seq int NOT NULL,
  speaker varchar(10) NOT NULL,
  start_ms int,
  end_ms int,
  text_masked text NOT NULL,
  stt_conf numeric(4,3),
  CONSTRAINT pk_utterance PRIMARY KEY (call_id, seq),
  CONSTRAINT fk_utterance_call_id FOREIGN KEY (call_id) REFERENCES tb_call(call_id) ON DELETE CASCADE
);
COMMENT ON TABLE tb_utterance IS 'STT 발화 (마스킹 후 저장)';
COMMENT ON COLUMN tb_utterance.call_id IS '콜';
COMMENT ON COLUMN tb_utterance.seq IS '발화 순번 (0부터, AI 근거 인덱스와 같음)';
COMMENT ON COLUMN tb_utterance.speaker IS 'AGENT / CUST';
COMMENT ON COLUMN tb_utterance.start_ms IS '시작(ms)';
COMMENT ON COLUMN tb_utterance.end_ms IS '종료(ms)';
COMMENT ON COLUMN tb_utterance.text_masked IS '발화 (개인정보 ● 마스킹)';
COMMENT ON COLUMN tb_utterance.stt_conf IS '인식 신뢰도';

CREATE TABLE tb_stt_job (
  stt_job_id varchar(60) NOT NULL,
  call_id varchar(40) NOT NULL,
  engine varchar(20) NOT NULL,
  mode varchar(10) NOT NULL,
  status varchar(10) NOT NULL,
  req_at timestamptz NOT NULL DEFAULT now(),
  done_at timestamptz,
  err_msg varchar(500),
  CONSTRAINT pk_stt_job PRIMARY KEY (stt_job_id),
  CONSTRAINT fk_stt_job_call_id FOREIGN KEY (call_id) REFERENCES tb_call(call_id)
);
CREATE INDEX ix_stt_call ON tb_stt_job (call_id);
COMMENT ON TABLE tb_stt_job IS 'STT 엔진 작업';
COMMENT ON COLUMN tb_stt_job.stt_job_id IS '엔진 job ID';
COMMENT ON COLUMN tb_stt_job.call_id IS '콜';
COMMENT ON COLUMN tb_stt_job.engine IS 'PVO / VOICEHUB_IMPORT / BROWSER';
COMMENT ON COLUMN tb_stt_job.mode IS 'STEREO / MONO_DIAR';
COMMENT ON COLUMN tb_stt_job.status IS 'QUEUED / RUNNING / DONE / FAILED';
COMMENT ON COLUMN tb_stt_job.req_at IS '요청';
COMMENT ON COLUMN tb_stt_job.done_at IS '완료';
COMMENT ON COLUMN tb_stt_job.err_msg IS '오류';

CREATE TABLE tb_ingest_job (
  job_id varchar(40) NOT NULL,
  call_id varchar(40) NOT NULL,
  channel varchar(10) NOT NULL,
  priority smallint NOT NULL DEFAULT 5,
  status varchar(12) NOT NULL DEFAULT 'RECEIVED',
  stage varchar(20),
  retry_cnt smallint NOT NULL DEFAULT 0,
  next_run_at timestamptz,
  err_msg varchar(500),
  received_at timestamptz NOT NULL DEFAULT now(),
  done_at timestamptz,
  elapsed_ms int,
  CONSTRAINT pk_ingest_job PRIMARY KEY (job_id),
  CONSTRAINT fk_ingest_job_call_id FOREIGN KEY (call_id) REFERENCES tb_call(call_id)
);
CREATE INDEX ix_job_pick ON tb_ingest_job (status, priority, received_at);
CREATE INDEX ix_job_call ON tb_ingest_job (call_id);
COMMENT ON TABLE tb_ingest_job IS '수신 큐 작업 (GW / 업로드 / 시드 공통)';
COMMENT ON COLUMN tb_ingest_job.job_id IS '작업 ID';
COMMENT ON COLUMN tb_ingest_job.call_id IS '콜';
COMMENT ON COLUMN tb_ingest_job.channel IS 'GW / UPLOAD / SEED / LIVE';
COMMENT ON COLUMN tb_ingest_job.priority IS '우선순위 (1 청약, 2 고령자, 5 일반)';
COMMENT ON COLUMN tb_ingest_job.status IS 'RECEIVED / PROCESSING / DONE / RETRY / FAILED';
COMMENT ON COLUMN tb_ingest_job.stage IS '현재 단계 (JUDGE / NORMALIZE / STT / MASK / QA / SAVE)';
COMMENT ON COLUMN tb_ingest_job.retry_cnt IS '재시도 횟수';
COMMENT ON COLUMN tb_ingest_job.next_run_at IS '다음 실행 시각';
COMMENT ON COLUMN tb_ingest_job.err_msg IS '오류';
COMMENT ON COLUMN tb_ingest_job.received_at IS '수신 시각';
COMMENT ON COLUMN tb_ingest_job.done_at IS '완료 시각';
COMMENT ON COLUMN tb_ingest_job.elapsed_ms IS '처리 시간';

CREATE TABLE tb_ingest_job_log (
  log_id bigserial,
  job_id varchar(40) NOT NULL,
  stage varchar(20) NOT NULL,
  level varchar(5) NOT NULL,
  msg varchar(500) NOT NULL,
  at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_ingest_job_log PRIMARY KEY (log_id),
  CONSTRAINT fk_ingest_job_log_job_id FOREIGN KEY (job_id) REFERENCES tb_ingest_job(job_id)
);
CREATE INDEX ix_joblog_job ON tb_ingest_job_log (job_id);
COMMENT ON TABLE tb_ingest_job_log IS '작업 단계 이력';
COMMENT ON COLUMN tb_ingest_job_log.log_id IS 'ID';
COMMENT ON COLUMN tb_ingest_job_log.job_id IS '작업';
COMMENT ON COLUMN tb_ingest_job_log.stage IS '단계';
COMMENT ON COLUMN tb_ingest_job_log.level IS 'ok / warn / err';
COMMENT ON COLUMN tb_ingest_job_log.msg IS '내용';
COMMENT ON COLUMN tb_ingest_job_log.at IS '시각';

CREATE TABLE tb_batch_schedule (
  schedule_id varchar(20) NOT NULL,
  active_yn boolean NOT NULL DEFAULT true,
  night_start time NOT NULL,
  night_end time NOT NULL,
  goal_time time NOT NULL,
  micro_every_min smallint NOT NULL,
  day_from time NOT NULL,
  day_to time NOT NULL,
  par_day smallint NOT NULL,
  par_night smallint NOT NULL,
  prio_sub boolean NOT NULL DEFAULT true,
  prio_elder boolean NOT NULL DEFAULT true,
  retry_max smallint NOT NULL DEFAULT 3,
  retry_gap_min smallint NOT NULL DEFAULT 10,
  holiday_mode varchar(10) NOT NULL DEFAULT 'PROCESS',
  updated_at timestamptz NOT NULL DEFAULT now(),
  updated_by varchar(50),
  CONSTRAINT pk_batch_schedule PRIMARY KEY (schedule_id)
);
COMMENT ON TABLE tb_batch_schedule IS '배치 스케줄 설정 (1행)';
COMMENT ON COLUMN tb_batch_schedule.schedule_id IS 'MAIN';
COMMENT ON COLUMN tb_batch_schedule.active_yn IS '운영/일시 정지';
COMMENT ON COLUMN tb_batch_schedule.night_start IS '정기 배치 시작';
COMMENT ON COLUMN tb_batch_schedule.night_end IS '정기 배치 종료';
COMMENT ON COLUMN tb_batch_schedule.goal_time IS '완료 목표';
COMMENT ON COLUMN tb_batch_schedule.micro_every_min IS '수시 처리 주기(분)';
COMMENT ON COLUMN tb_batch_schedule.day_from IS '수시 처리 시작';
COMMENT ON COLUMN tb_batch_schedule.day_to IS '수시 처리 종료';
COMMENT ON COLUMN tb_batch_schedule.par_day IS '동시 처리 수 (상담 시간)';
COMMENT ON COLUMN tb_batch_schedule.par_night IS '동시 처리 수 (야간)';
COMMENT ON COLUMN tb_batch_schedule.prio_sub IS '청약 우선';
COMMENT ON COLUMN tb_batch_schedule.prio_elder IS '고령자 우선';
COMMENT ON COLUMN tb_batch_schedule.retry_max IS '재시도 횟수';
COMMENT ON COLUMN tb_batch_schedule.retry_gap_min IS '재시도 간격(분)';
COMMENT ON COLUMN tb_batch_schedule.holiday_mode IS 'PROCESS / SKIP';
COMMENT ON COLUMN tb_batch_schedule.updated_at IS '수정 일시';
COMMENT ON COLUMN tb_batch_schedule.updated_by IS '수정자';

CREATE TABLE tb_batch_schedule_hist (
  hist_id bigserial,
  schedule_id varchar(20) NOT NULL,
  diff text NOT NULL,
  reason varchar(300) NOT NULL,
  changed_by varchar(50) NOT NULL,
  changed_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_batch_schedule_hist PRIMARY KEY (hist_id),
  CONSTRAINT fk_batch_schedule_hist_schedule_id FOREIGN KEY (schedule_id) REFERENCES tb_batch_schedule(schedule_id)
);
COMMENT ON TABLE tb_batch_schedule_hist IS '배치 스케줄 변경 이력';
COMMENT ON COLUMN tb_batch_schedule_hist.hist_id IS 'ID';
COMMENT ON COLUMN tb_batch_schedule_hist.schedule_id IS '스케줄';
COMMENT ON COLUMN tb_batch_schedule_hist.diff IS '변경 내용 (전 → 후)';
COMMENT ON COLUMN tb_batch_schedule_hist.reason IS '변경 사유';
COMMENT ON COLUMN tb_batch_schedule_hist.changed_by IS '변경자';
COMMENT ON COLUMN tb_batch_schedule_hist.changed_at IS '변경 시각';

CREATE TABLE tb_transfer (
  xfer_dt date NOT NULL,
  center_id varchar(20) NOT NULL,
  sent_cnt int NOT NULL,
  recv_cnt int NOT NULL,
  missing_cnt int NOT NULL,
  status varchar(10) NOT NULL,
  CONSTRAINT pk_transfer PRIMARY KEY (xfer_dt, center_id),
  CONSTRAINT fk_transfer_center_id FOREIGN KEY (center_id) REFERENCES tb_center(center_id)
);
COMMENT ON TABLE tb_transfer IS '녹취 전송 점검 (일자/센터별 건수 대조)';
COMMENT ON COLUMN tb_transfer.xfer_dt IS '일자';
COMMENT ON COLUMN tb_transfer.center_id IS '센터';
COMMENT ON COLUMN tb_transfer.sent_cnt IS '녹취 시스템 전송 건수';
COMMENT ON COLUMN tb_transfer.recv_cnt IS '수신 건수';
COMMENT ON COLUMN tb_transfer.missing_cnt IS '누락 건수';
COMMENT ON COLUMN tb_transfer.status IS 'OK / MISSING / RESENT';

CREATE TABLE tb_ai_eval (
  call_id varchar(40) NOT NULL,
  rubric_id varchar(30) NOT NULL,
  engine varchar(20) NOT NULL,
  model varchar(60),
  ai_total numeric(5,1) NOT NULL,
  conf smallint NOT NULL,
  summary text,
  outcome varchar(20),
  reason text,
  speech_rate numeric(4,2),
  fut_kind varchar(10),
  fut_level varchar(5),
  fut_why text,
  pii jsonb,
  raw jsonb NOT NULL,
  evaluated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_ai_eval PRIMARY KEY (call_id),
  CONSTRAINT fk_ai_eval_call_id FOREIGN KEY (call_id) REFERENCES tb_call(call_id) ON DELETE CASCADE,
  CONSTRAINT fk_ai_eval_rubric_id FOREIGN KEY (rubric_id) REFERENCES tb_rubric(rubric_id)
);
COMMENT ON TABLE tb_ai_eval IS 'AI 평가 결과 (콜별 최신 1건, 원판정 보존)';
COMMENT ON COLUMN tb_ai_eval.call_id IS '콜';
COMMENT ON COLUMN tb_ai_eval.rubric_id IS '평가 기준';
COMMENT ON COLUMN tb_ai_eval.engine IS 'CLAUDE / SLLM / PVO_QA';
COMMENT ON COLUMN tb_ai_eval.model IS '모델명';
COMMENT ON COLUMN tb_ai_eval.ai_total IS 'AI 원점수';
COMMENT ON COLUMN tb_ai_eval.conf IS '전체 신뢰도 (0~100)';
COMMENT ON COLUMN tb_ai_eval.summary IS '요약';
COMMENT ON COLUMN tb_ai_eval.outcome IS '결과 (청약/보류/거절)';
COMMENT ON COLUMN tb_ai_eval.reason IS '결정 요인';
COMMENT ON COLUMN tb_ai_eval.speech_rate IS '측정 말 속도 (음절/초)';
COMMENT ON COLUMN tb_ai_eval.fut_kind IS '예측 종류 (유지/계약)';
COMMENT ON COLUMN tb_ai_eval.fut_level IS 'high / mid / low';
COMMENT ON COLUMN tb_ai_eval.fut_why IS '예측 근거';
COMMENT ON COLUMN tb_ai_eval.pii IS '추가 마스킹 대상';
COMMENT ON COLUMN tb_ai_eval.raw IS '엔진 원응답 전체';
COMMENT ON COLUMN tb_ai_eval.evaluated_at IS '평가 시각';

CREATE TABLE tb_ai_eval_check (
  call_id varchar(40) NOT NULL,
  item_id varchar(20) NOT NULL,
  check_id varchar(10) NOT NULL,
  verdict varchar(2) NOT NULL,
  got_pts numeric(5,1) NOT NULL,
  evidence int[],
  note text,
  item_conf smallint,
  CONSTRAINT pk_ai_eval_check PRIMARY KEY (call_id, item_id, check_id),
  CONSTRAINT fk_ai_eval_check_call_id FOREIGN KEY (call_id) REFERENCES tb_ai_eval(call_id) ON DELETE CASCADE
);
COMMENT ON TABLE tb_ai_eval_check IS '체크 포인트별 AI 판정';
COMMENT ON COLUMN tb_ai_eval_check.call_id IS '콜';
COMMENT ON COLUMN tb_ai_eval_check.item_id IS '항목';
COMMENT ON COLUMN tb_ai_eval_check.check_id IS '체크 포인트';
COMMENT ON COLUMN tb_ai_eval_check.verdict IS 'Y / P / N / NA';
COMMENT ON COLUMN tb_ai_eval_check.got_pts IS '획득 점수';
COMMENT ON COLUMN tb_ai_eval_check.evidence IS '근거 발화 seq';
COMMENT ON COLUMN tb_ai_eval_check.note IS '판정 사유';
COMMENT ON COLUMN tb_ai_eval_check.item_conf IS '항목 신뢰도';

CREATE TABLE tb_qa_adjust (
  adjust_id bigserial,
  call_id varchar(40) NOT NULL,
  item_id varchar(20) NOT NULL,
  check_id varchar(10) NOT NULL,
  from_verdict varchar(2) NOT NULL,
  to_verdict varchar(2) NOT NULL,
  reason varchar(500) NOT NULL,
  src varchar(20) NOT NULL,
  appeal_id varchar(30),
  adjusted_by varchar(50) NOT NULL,
  adjusted_at timestamptz NOT NULL DEFAULT now(),
  current_yn boolean NOT NULL DEFAULT true,
  CONSTRAINT pk_qa_adjust PRIMARY KEY (adjust_id),
  CONSTRAINT fk_qa_adjust_call_id FOREIGN KEY (call_id) REFERENCES tb_call(call_id)
);
CREATE INDEX ix_adj_call ON tb_qa_adjust (call_id, item_id, check_id);
COMMENT ON TABLE tb_qa_adjust IS '평가자 조정 (체크 포인트 단위, 이력)';
COMMENT ON COLUMN tb_qa_adjust.adjust_id IS 'ID';
COMMENT ON COLUMN tb_qa_adjust.call_id IS '콜';
COMMENT ON COLUMN tb_qa_adjust.item_id IS '항목';
COMMENT ON COLUMN tb_qa_adjust.check_id IS '체크 포인트';
COMMENT ON COLUMN tb_qa_adjust.from_verdict IS '조정 전';
COMMENT ON COLUMN tb_qa_adjust.to_verdict IS '조정 후';
COMMENT ON COLUMN tb_qa_adjust.reason IS '수정 사유 (필수)';
COMMENT ON COLUMN tb_qa_adjust.src IS 'REVIEW 검증 / APPEAL 재평가 / QA2 2차';
COMMENT ON COLUMN tb_qa_adjust.appeal_id IS '관련 재평가 요청';
COMMENT ON COLUMN tb_qa_adjust.adjusted_by IS '조정자';
COMMENT ON COLUMN tb_qa_adjust.adjusted_at IS '시각';
COMMENT ON COLUMN tb_qa_adjust.current_yn IS '현재 유효 여부';

CREATE TABLE tb_qa_review (
  call_id varchar(40) NOT NULL,
  result varchar(10) NOT NULL,
  memo text,
  reviewed_by varchar(50) NOT NULL,
  reviewed_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_qa_review PRIMARY KEY (call_id),
  CONSTRAINT fk_qa_review_call_id FOREIGN KEY (call_id) REFERENCES tb_call(call_id) ON DELETE CASCADE
);
COMMENT ON TABLE tb_qa_review IS '검증 확정';
COMMENT ON COLUMN tb_qa_review.call_id IS '콜';
COMMENT ON COLUMN tb_qa_review.result IS 'CONFIRM 확정 / RISK 위험 조치';
COMMENT ON COLUMN tb_qa_review.memo IS '의견';
COMMENT ON COLUMN tb_qa_review.reviewed_by IS '검증자';
COMMENT ON COLUMN tb_qa_review.reviewed_at IS '시각';

CREATE TABLE tb_cust_profile (
  call_id varchar(40) NOT NULL,
  persona text,
  interest text[],
  pain text[],
  objection text[],
  drop_seq int,
  answers jsonb,
  crm_input jsonb,
  mismatch jsonb,
  CONSTRAINT pk_cust_profile PRIMARY KEY (call_id),
  CONSTRAINT fk_cust_profile_call_id FOREIGN KEY (call_id) REFERENCES tb_call(call_id) ON DELETE CASCADE
);
COMMENT ON TABLE tb_cust_profile IS 'AI 추출 고객 프로필/답변';
COMMENT ON COLUMN tb_cust_profile.call_id IS '콜';
COMMENT ON COLUMN tb_cust_profile.persona IS '페르소나';
COMMENT ON COLUMN tb_cust_profile.interest IS '관심사';
COMMENT ON COLUMN tb_cust_profile.pain IS '페인포인트';
COMMENT ON COLUMN tb_cust_profile.objection IS '거절/우려';
COMMENT ON COLUMN tb_cust_profile.drop_seq IS '망설임 발화';
COMMENT ON COLUMN tb_cust_profile.answers IS '고객 답변 (상품/보험료/고지/동의)';
COMMENT ON COLUMN tb_cust_profile.crm_input IS '청약 전산 입력값';
COMMENT ON COLUMN tb_cust_profile.mismatch IS '입력값 불일치 (규칙 비교)';

CREATE TABLE tb_call_reason (
  call_id varchar(40) NOT NULL,
  summary text NOT NULL,
  reasons jsonb NOT NULL,
  emotion jsonb NOT NULL,
  analyzed_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_call_reason PRIMARY KEY (call_id),
  CONSTRAINT fk_call_reason_call_id FOREIGN KEY (call_id) REFERENCES tb_call(call_id) ON DELETE CASCADE
);
COMMENT ON TABLE tb_call_reason IS 'AI 낮은 이유/고객 감정 분석';
COMMENT ON COLUMN tb_call_reason.call_id IS '콜';
COMMENT ON COLUMN tb_call_reason.summary IS '요약';
COMMENT ON COLUMN tb_call_reason.reasons IS '낮은 이유 [{title, why, ev[], better}]';
COMMENT ON COLUMN tb_call_reason.emotion IS '감정 흐름/원인/전환점';
COMMENT ON COLUMN tb_call_reason.analyzed_at IS '시각';

CREATE TABLE tb_qa_calib (
  calib_id bigserial,
  rubric_id varchar(30) NOT NULL,
  item_id varchar(20) NOT NULL,
  accept_rate numeric(5,1) NOT NULL,
  memo text,
  status varchar(10) NOT NULL,
  created_by varchar(50) NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_qa_calib PRIMARY KEY (calib_id),
  CONSTRAINT fk_qa_calib_rubric_id FOREIGN KEY (rubric_id) REFERENCES tb_rubric(rubric_id)
);
COMMENT ON TABLE tb_qa_calib IS 'AI 평가 기준 보정 과제 (이의 통계 기반)';
COMMENT ON COLUMN tb_qa_calib.calib_id IS 'ID';
COMMENT ON COLUMN tb_qa_calib.rubric_id IS '평가 기준';
COMMENT ON COLUMN tb_qa_calib.item_id IS '항목';
COMMENT ON COLUMN tb_qa_calib.accept_rate IS '이의 반영률(%)';
COMMENT ON COLUMN tb_qa_calib.memo IS '보정 내용';
COMMENT ON COLUMN tb_qa_calib.status IS 'OPEN / DONE';
COMMENT ON COLUMN tb_qa_calib.created_by IS '등록자';
COMMENT ON COLUMN tb_qa_calib.created_at IS '생성 일시';

CREATE TABLE tb_appeal (
  appeal_id varchar(30) NOT NULL,
  call_id varchar(40) NOT NULL,
  agent_id varchar(20) NOT NULL,
  item_id varchar(20) NOT NULL,
  check_id varchar(10) NOT NULL,
  ai_verdict varchar(2) NOT NULL,
  want_verdict varchar(2) NOT NULL,
  reason text NOT NULL,
  evidence int[],
  stage varchar(20) NOT NULL,
  due_at timestamptz,
  lead_verdict varchar(2),
  lead_memo text,
  lead_by varchar(50),
  lead_at timestamptz,
  lv2_reason text,
  qa_memo text,
  qa_by varchar(50),
  final_yn boolean NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_appeal PRIMARY KEY (appeal_id),
  CONSTRAINT fk_appeal_call_id FOREIGN KEY (call_id) REFERENCES tb_call(call_id),
  CONSTRAINT fk_appeal_agent_id FOREIGN KEY (agent_id) REFERENCES tb_agent(agent_id)
);
CREATE INDEX ix_appeal_call ON tb_appeal (call_id);
CREATE INDEX ix_appeal_stage ON tb_appeal (stage);
COMMENT ON TABLE tb_appeal IS '재평가 요청 (체크 포인트 단위)';
COMMENT ON COLUMN tb_appeal.appeal_id IS '요청 번호';
COMMENT ON COLUMN tb_appeal.call_id IS '콜';
COMMENT ON COLUMN tb_appeal.agent_id IS '요청 상담사';
COMMENT ON COLUMN tb_appeal.item_id IS '항목';
COMMENT ON COLUMN tb_appeal.check_id IS '체크 포인트';
COMMENT ON COLUMN tb_appeal.ai_verdict IS 'AI 판정';
COMMENT ON COLUMN tb_appeal.want_verdict IS '요청 판정';
COMMENT ON COLUMN tb_appeal.reason IS '이의 사유';
COMMENT ON COLUMN tb_appeal.evidence IS '근거 발화';
COMMENT ON COLUMN tb_appeal.stage IS '팀장 재평가 / QA 재평가 / 승인 / 반려';
COMMENT ON COLUMN tb_appeal.due_at IS '처리 기한';
COMMENT ON COLUMN tb_appeal.lead_verdict IS '팀장 판정';
COMMENT ON COLUMN tb_appeal.lead_memo IS '팀장 의견';
COMMENT ON COLUMN tb_appeal.lead_by IS '팀장';
COMMENT ON COLUMN tb_appeal.lead_at IS '팀장 처리 시각';
COMMENT ON COLUMN tb_appeal.lv2_reason IS '2차 재평가 사유';
COMMENT ON COLUMN tb_appeal.qa_memo IS 'QA 의견';
COMMENT ON COLUMN tb_appeal.qa_by IS 'QA 담당';
COMMENT ON COLUMN tb_appeal.final_yn IS '최종 여부';
COMMENT ON COLUMN tb_appeal.created_at IS '생성 일시';

CREATE TABLE tb_appeal_hist (
  hist_id bigserial,
  appeal_id varchar(30) NOT NULL,
  action varchar(30) NOT NULL,
  memo text,
  acted_by varchar(50) NOT NULL,
  acted_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_appeal_hist PRIMARY KEY (hist_id),
  CONSTRAINT fk_appeal_hist_appeal_id FOREIGN KEY (appeal_id) REFERENCES tb_appeal(appeal_id)
);
COMMENT ON TABLE tb_appeal_hist IS '재평가 처리 이력';
COMMENT ON COLUMN tb_appeal_hist.hist_id IS 'ID';
COMMENT ON COLUMN tb_appeal_hist.appeal_id IS '요청';
COMMENT ON COLUMN tb_appeal_hist.action IS '요청 / 팀장 반영 / 팀장 유지 / 2차 요청 / QA 반영 / QA 유지';
COMMENT ON COLUMN tb_appeal_hist.memo IS '의견';
COMMENT ON COLUMN tb_appeal_hist.acted_by IS '처리자';
COMMENT ON COLUMN tb_appeal_hist.acted_at IS '시각';

CREATE TABLE tb_eval_ack (
  call_id varchar(40) NOT NULL,
  agent_id varchar(20) NOT NULL,
  ack_type varchar(10) NOT NULL,
  acked_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_eval_ack PRIMARY KEY (call_id),
  CONSTRAINT fk_eval_ack_call_id FOREIGN KEY (call_id) REFERENCES tb_call(call_id) ON DELETE CASCADE,
  CONSTRAINT fk_eval_ack_agent_id FOREIGN KEY (agent_id) REFERENCES tb_agent(agent_id)
);
COMMENT ON TABLE tb_eval_ack IS '평가 확인 (이의 없음 / 7일 자동 확인)';
COMMENT ON COLUMN tb_eval_ack.call_id IS '콜';
COMMENT ON COLUMN tb_eval_ack.agent_id IS '상담사';
COMMENT ON COLUMN tb_eval_ack.ack_type IS 'MANUAL / AUTO';
COMMENT ON COLUMN tb_eval_ack.acked_at IS '시각';

CREATE TABLE tb_self_eval (
  call_id varchar(40) NOT NULL,
  agent_id varchar(20) NOT NULL,
  verdicts jsonb NOT NULL,
  memo text,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_self_eval PRIMARY KEY (call_id, agent_id),
  CONSTRAINT fk_self_eval_call_id FOREIGN KEY (call_id) REFERENCES tb_call(call_id) ON DELETE CASCADE,
  CONSTRAINT fk_self_eval_agent_id FOREIGN KEY (agent_id) REFERENCES tb_agent(agent_id)
);
COMMENT ON TABLE tb_self_eval IS '상담사 셀프 평가 (점수 미반영)';
COMMENT ON COLUMN tb_self_eval.call_id IS '콜';
COMMENT ON COLUMN tb_self_eval.agent_id IS '상담사';
COMMENT ON COLUMN tb_self_eval.verdicts IS '체크 포인트별 셀프 판정';
COMMENT ON COLUMN tb_self_eval.memo IS '메모';
COMMENT ON COLUMN tb_self_eval.created_at IS '생성 일시';

CREATE TABLE tb_daily_coaching (
  agent_id varchar(20) NOT NULL,
  coach_dt date NOT NULL,
  basis jsonb NOT NULL,
  content jsonb NOT NULL,
  ack_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_daily_coaching PRIMARY KEY (agent_id, coach_dt),
  CONSTRAINT fk_daily_coaching_agent_id FOREIGN KEY (agent_id) REFERENCES tb_agent(agent_id)
);
COMMENT ON TABLE tb_daily_coaching IS '데일리 코칭 (상담사별 전날까지 AI 평가 기반)';
COMMENT ON COLUMN tb_daily_coaching.agent_id IS '상담사';
COMMENT ON COLUMN tb_daily_coaching.coach_dt IS '코칭 일자';
COMMENT ON COLUMN tb_daily_coaching.basis IS '근거 (사용한 콜/항목 집계)';
COMMENT ON COLUMN tb_daily_coaching.content IS 'AI 코칭 내용';
COMMENT ON COLUMN tb_daily_coaching.ack_at IS '상담사 확인';
COMMENT ON COLUMN tb_daily_coaching.created_at IS '생성 일시';

CREATE TABLE tb_coaching (
  coaching_id bigserial,
  agent_id varchar(20) NOT NULL,
  call_id varchar(40),
  kind varchar(20) NOT NULL,
  content text NOT NULL,
  status varchar(10) NOT NULL,
  created_by varchar(50) NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_coaching PRIMARY KEY (coaching_id),
  CONSTRAINT fk_coaching_agent_id FOREIGN KEY (agent_id) REFERENCES tb_agent(agent_id),
  CONSTRAINT fk_coaching_call_id FOREIGN KEY (call_id) REFERENCES tb_call(call_id)
);
CREATE INDEX ix_coach_agent ON tb_coaching (agent_id);
COMMENT ON TABLE tb_coaching IS '팀장 코칭 기록/피드백';
COMMENT ON COLUMN tb_coaching.coaching_id IS 'ID';
COMMENT ON COLUMN tb_coaching.agent_id IS '상담사';
COMMENT ON COLUMN tb_coaching.call_id IS '관련 콜';
COMMENT ON COLUMN tb_coaching.kind IS 'COACH 코칭 / FEEDBACK 피드백 / AFTERCARE 사후 관리';
COMMENT ON COLUMN tb_coaching.content IS '내용';
COMMENT ON COLUMN tb_coaching.status IS 'OPEN / DONE';
COMMENT ON COLUMN tb_coaching.created_by IS '작성자';
COMMENT ON COLUMN tb_coaching.created_at IS '생성 일시';

CREATE TABLE tb_coach_qa (
  qa_id bigserial,
  user_id varchar(50) NOT NULL,
  question text NOT NULL,
  answer jsonb NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_coach_qa PRIMARY KEY (qa_id)
);
COMMENT ON TABLE tb_coach_qa IS '코칭 질의 (AI 답변)';
COMMENT ON COLUMN tb_coach_qa.qa_id IS 'ID';
COMMENT ON COLUMN tb_coach_qa.user_id IS '질문자';
COMMENT ON COLUMN tb_coach_qa.question IS '질문';
COMMENT ON COLUMN tb_coach_qa.answer IS 'AI 답변 (근거 콜/발화, KMS)';
COMMENT ON COLUMN tb_coach_qa.created_at IS '생성 일시';

CREATE TABLE tb_kdb_case (
  case_id varchar(60) NOT NULL,
  kind varchar(10) NOT NULL,
  src varchar(30) NOT NULL,
  call_id varchar(40) NOT NULL,
  utt_seq int NOT NULL,
  title varchar(200) NOT NULL,
  why text NOT NULL,
  tip text,
  status varchar(10) NOT NULL,
  decided_by varchar(50),
  decide_memo text,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_kdb_case PRIMARY KEY (case_id),
  CONSTRAINT fk_kdb_case_call_id FOREIGN KEY (call_id) REFERENCES tb_call(call_id)
);
COMMENT ON TABLE tb_kdb_case IS '우수/개선 사례 (Knowledge DB)';
COMMENT ON COLUMN tb_kdb_case.case_id IS '사례 ID';
COMMENT ON COLUMN tb_kdb_case.kind IS 'GOOD 우수 / BAD 개선';
COMMENT ON COLUMN tb_kdb_case.src IS 'AI 평가 / 세일즈톡 인사이트';
COMMENT ON COLUMN tb_kdb_case.call_id IS '콜';
COMMENT ON COLUMN tb_kdb_case.utt_seq IS '대표 발화';
COMMENT ON COLUMN tb_kdb_case.title IS '제목';
COMMENT ON COLUMN tb_kdb_case.why IS '이유';
COMMENT ON COLUMN tb_kdb_case.tip IS '응대 요령';
COMMENT ON COLUMN tb_kdb_case.status IS 'CANDIDATE / APPROVED / REJECTED';
COMMENT ON COLUMN tb_kdb_case.decided_by IS '승인/반려자';
COMMENT ON COLUMN tb_kdb_case.decide_memo IS '사유';
COMMENT ON COLUMN tb_kdb_case.created_at IS '생성 일시';

CREATE TABLE tb_tutor_session (
  session_id varchar(40) NOT NULL,
  agent_id varchar(20) NOT NULL,
  scenario jsonb NOT NULL,
  mode varchar(10) NOT NULL,
  tts_persona jsonb,
  turns jsonb NOT NULL,
  score numeric(5,1),
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_tutor_session PRIMARY KEY (session_id),
  CONSTRAINT fk_tutor_session_agent_id FOREIGN KEY (agent_id) REFERENCES tb_agent(agent_id)
);
COMMENT ON TABLE tb_tutor_session IS 'AI Tutor 롤플레이';
COMMENT ON COLUMN tb_tutor_session.session_id IS '세션 ID';
COMMENT ON COLUMN tb_tutor_session.agent_id IS '상담사';
COMMENT ON COLUMN tb_tutor_session.scenario IS 'AI 생성 시나리오';
COMMENT ON COLUMN tb_tutor_session.mode IS 'TEXT / VOICE';
COMMENT ON COLUMN tb_tutor_session.tts_persona IS '고객 음성 페르소나';
COMMENT ON COLUMN tb_tutor_session.turns IS '대화와 턴별 평가';
COMMENT ON COLUMN tb_tutor_session.score IS '최종 점수';
COMMENT ON COLUMN tb_tutor_session.created_at IS '생성 일시';

CREATE TABLE tb_agent_stat (
  agent_id varchar(20) NOT NULL,
  stat_month char(7) NOT NULL,
  conv_rate numeric(5,2) NOT NULL,
  qa_base numeric(5,2) NOT NULL,
  qa_base_n int NOT NULL,
  wd_rate numeric(5,2),
  keep_rate numeric(5,2),
  later_rate numeric(5,2),
  eff_score numeric(5,2),
  data_src varchar(10) NOT NULL,
  CONSTRAINT pk_agent_stat PRIMARY KEY (agent_id, stat_month),
  CONSTRAINT fk_agent_stat_agent_id FOREIGN KEY (agent_id) REFERENCES tb_agent(agent_id)
);
COMMENT ON TABLE tb_agent_stat IS '상담사 성과 기준값 (목업/기간계 집계)';
COMMENT ON COLUMN tb_agent_stat.agent_id IS '상담사';
COMMENT ON COLUMN tb_agent_stat.stat_month IS '기준 월 (2026-12)';
COMMENT ON COLUMN tb_agent_stat.conv_rate IS '청약 전환율(%)';
COMMENT ON COLUMN tb_agent_stat.qa_base IS 'QA 평균 (기존 평가)';
COMMENT ON COLUMN tb_agent_stat.qa_base_n IS 'QA 평가 건수 (목업은 20 가정)';
COMMENT ON COLUMN tb_agent_stat.wd_rate IS '철회율';
COMMENT ON COLUMN tb_agent_stat.keep_rate IS '유지율 (13회차)';
COMMENT ON COLUMN tb_agent_stat.later_rate IS '미청약 후속 계약율';
COMMENT ON COLUMN tb_agent_stat.eff_score IS '효율지표';
COMMENT ON COLUMN tb_agent_stat.data_src IS 'MOCK / REAL';

CREATE TABLE tb_analysis_run (
  run_id bigserial,
  kind varchar(20) NOT NULL,
  scope jsonb,
  result jsonb NOT NULL,
  engine varchar(20) NOT NULL,
  run_by varchar(50) NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_analysis_run PRIMARY KEY (run_id)
);
CREATE INDEX ix_run_kind ON tb_analysis_run (kind, created_at);
COMMENT ON TABLE tb_analysis_run IS 'AI 분석 실행 결과 (인사이트/요인/추천)';
COMMENT ON COLUMN tb_analysis_run.run_id IS 'ID';
COMMENT ON COLUMN tb_analysis_run.kind IS 'INSIGHT / FACTOR / RECOMMEND';
COMMENT ON COLUMN tb_analysis_run.scope IS '대상 (센터/팀/콜 목록)';
COMMENT ON COLUMN tb_analysis_run.result IS 'AI 결과';
COMMENT ON COLUMN tb_analysis_run.engine IS 'CLAUDE / SLLM';
COMMENT ON COLUMN tb_analysis_run.run_by IS '실행자';
COMMENT ON COLUMN tb_analysis_run.created_at IS '생성 일시';

CREATE TABLE tb_live_alert (
  alert_id varchar(40) NOT NULL,
  call_id varchar(40) NOT NULL,
  kind varchar(20) NOT NULL,
  msg text NOT NULL,
  utt_seq int,
  status varchar(10) NOT NULL DEFAULT 'OPEN',
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_live_alert PRIMARY KEY (alert_id),
  CONSTRAINT fk_live_alert_call_id FOREIGN KEY (call_id) REFERENCES tb_call(call_id)
);
COMMENT ON TABLE tb_live_alert IS '실시간 감독자 알림';
COMMENT ON COLUMN tb_live_alert.alert_id IS 'ID';
COMMENT ON COLUMN tb_live_alert.call_id IS '콜';
COMMENT ON COLUMN tb_live_alert.kind IS 'BANWORD / AI_WARN / NEG_EMOTION';
COMMENT ON COLUMN tb_live_alert.msg IS '내용';
COMMENT ON COLUMN tb_live_alert.utt_seq IS '발화';
COMMENT ON COLUMN tb_live_alert.status IS 'OPEN / ACK';
COMMENT ON COLUMN tb_live_alert.created_at IS '생성 일시';

CREATE TABLE tb_customer (
  cust_id varchar(20) NOT NULL,
  cust_label varchar(100) NOT NULL,
  age smallint NOT NULL,
  sex char(1) NOT NULL,
  CONSTRAINT pk_customer PRIMARY KEY (cust_id)
);
COMMENT ON TABLE tb_customer IS '고객 (가상, 실제는 CRM 연계 키만)';
COMMENT ON COLUMN tb_customer.cust_id IS '고객 ID';
COMMENT ON COLUMN tb_customer.cust_label IS '표시명 (40세 남성 / 직장인)';
COMMENT ON COLUMN tb_customer.age IS '나이';
COMMENT ON COLUMN tb_customer.sex IS 'M / F';

CREATE TABLE tb_cov_consent (
  consent_id bigserial,
  cust_id varchar(20) NOT NULL,
  scope varchar(100) NOT NULL,
  agreed_at timestamptz NOT NULL DEFAULT now(),
  expire_at timestamptz,
  CONSTRAINT pk_cov_consent PRIMARY KEY (consent_id),
  CONSTRAINT fk_cov_consent_cust_id FOREIGN KEY (cust_id) REFERENCES tb_customer(cust_id)
);
COMMENT ON TABLE tb_cov_consent IS '보장분석 조회 동의';
COMMENT ON COLUMN tb_cov_consent.consent_id IS 'ID';
COMMENT ON COLUMN tb_cov_consent.cust_id IS '고객';
COMMENT ON COLUMN tb_cov_consent.scope IS '동의 범위';
COMMENT ON COLUMN tb_cov_consent.agreed_at IS '동의 시각';
COMMENT ON COLUMN tb_cov_consent.expire_at IS '만료';

CREATE TABLE tb_cov_snapshot (
  snap_id bigserial,
  cust_id varchar(20) NOT NULL,
  contracts jsonb NOT NULL,
  gaps jsonb NOT NULL,
  ai_result jsonb,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_cov_snapshot PRIMARY KEY (snap_id),
  CONSTRAINT fk_cov_snapshot_cust_id FOREIGN KEY (cust_id) REFERENCES tb_customer(cust_id)
);
COMMENT ON TABLE tb_cov_snapshot IS '보장 조회 결과 (표준 담보 코드로 정리)';
COMMENT ON COLUMN tb_cov_snapshot.snap_id IS 'ID';
COMMENT ON COLUMN tb_cov_snapshot.cust_id IS '고객';
COMMENT ON COLUMN tb_cov_snapshot.contracts IS '보유 계약/담보';
COMMENT ON COLUMN tb_cov_snapshot.gaps IS '공백 계산';
COMMENT ON COLUMN tb_cov_snapshot.ai_result IS 'AI 설명/제안';
COMMENT ON COLUMN tb_cov_snapshot.created_at IS '생성 일시';

CREATE TABLE tb_cov_link (
  link_id varchar(40) NOT NULL,
  cust_id varchar(20) NOT NULL,
  expire_at timestamptz NOT NULL,
  views jsonb,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_cov_link PRIMARY KEY (link_id),
  CONSTRAINT fk_cov_link_cust_id FOREIGN KEY (cust_id) REFERENCES tb_customer(cust_id)
);
COMMENT ON TABLE tb_cov_link IS '셀프 보장분석 URL';
COMMENT ON COLUMN tb_cov_link.link_id IS '토큰';
COMMENT ON COLUMN tb_cov_link.cust_id IS '고객';
COMMENT ON COLUMN tb_cov_link.expire_at IS '만료 (7일)';
COMMENT ON COLUMN tb_cov_link.views IS '열람 이력';
COMMENT ON COLUMN tb_cov_link.created_at IS '생성 일시';

CREATE TABLE tb_api_call_log (
  log_id bigserial,
  target varchar(20) NOT NULL,
  endpoint varchar(200) NOT NULL,
  call_id varchar(40),
  status_code int,
  elapsed_ms int,
  req_summary jsonb,
  err_msg varchar(500),
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT pk_api_call_log PRIMARY KEY (log_id)
);
CREATE INDEX ix_api_target ON tb_api_call_log (target, created_at);
COMMENT ON TABLE tb_api_call_log IS '외부 엔진/시스템 호출 로그 (STT/TTS/LLM/보장분석)';
COMMENT ON COLUMN tb_api_call_log.log_id IS 'ID';
COMMENT ON COLUMN tb_api_call_log.target IS 'STT / TTS / LLM / KMS / COV / CRM';
COMMENT ON COLUMN tb_api_call_log.endpoint IS '경로';
COMMENT ON COLUMN tb_api_call_log.call_id IS '관련 콜';
COMMENT ON COLUMN tb_api_call_log.status_code IS '응답 코드';
COMMENT ON COLUMN tb_api_call_log.elapsed_ms IS '소요';
COMMENT ON COLUMN tb_api_call_log.req_summary IS '요청 요약 (개인정보 제외)';
COMMENT ON COLUMN tb_api_call_log.err_msg IS '오류';
COMMENT ON COLUMN tb_api_call_log.created_at IS '생성 일시';

CREATE TABLE tb_audit_log (
  audit_id bigserial,
  at timestamptz NOT NULL DEFAULT now(),
  user_id varchar(50) NOT NULL,
  role_cd varchar(20),
  action varchar(100) NOT NULL,
  target varchar(300),
  ip varchar(45),
  CONSTRAINT pk_audit_log PRIMARY KEY (audit_id)
);
CREATE INDEX ix_audit_at ON tb_audit_log (at);
COMMENT ON TABLE tb_audit_log IS '감사 로그';
COMMENT ON COLUMN tb_audit_log.audit_id IS 'ID';
COMMENT ON COLUMN tb_audit_log.at IS '시각';
COMMENT ON COLUMN tb_audit_log.user_id IS '사용자';
COMMENT ON COLUMN tb_audit_log.role_cd IS '역할';
COMMENT ON COLUMN tb_audit_log.action IS '행위';
COMMENT ON COLUMN tb_audit_log.target IS '대상';
COMMENT ON COLUMN tb_audit_log.ip IS '접속 IP';

-- ===== 화면 연동용 뷰 =====
-- 상담사 QA: 목업/기존 평가 기준값 + 실제 AI 평가 콜(조정 반영 점수) 가중 평균
CREATE VIEW v_agent_qa AS
SELECT a.agent_id, a.team_id, s.stat_month, s.qa_base, s.qa_base_n,
       COALESCE(r.real_n,0) AS real_n, r.real_avg,
       ROUND((s.qa_base*s.qa_base_n + COALESCE(r.real_sum,0)) / NULLIF(s.qa_base_n + COALESCE(r.real_n,0),0), 2) AS qa_blend,
       s.conv_rate, s.wd_rate, s.keep_rate, s.later_rate, s.eff_score
FROM tb_agent a
JOIN tb_agent_stat s ON s.agent_id = a.agent_id
LEFT JOIN (SELECT c.agent_id, COUNT(*) real_n, SUM(c.score) real_sum, ROUND(AVG(c.score),2) real_avg
           FROM tb_call c JOIN tb_ai_eval e ON e.call_id = c.call_id
           WHERE c.score IS NOT NULL AND c.call_type <> 'LIVE'
           GROUP BY c.agent_id) r ON r.agent_id = a.agent_id;
COMMENT ON VIEW v_agent_qa IS '상담사 스코어 화면: 목업 기준값과 실제 AI 평가를 합산';

-- 검증 대기: 확정 전 콜, 실제 분석 콜 먼저, 위험/고령자/신뢰도 순
CREATE VIEW v_review_queue AS
SELECT c.call_id, c.data_src, c.agent_id, c.prod_cd, c.call_type, c.cust_age, c.elder_yn, c.rec_layout,
       c.call_start_at, COALESCE(c.score,(c.mock_meta->>'score')::numeric) AS score, COALESCE(c.risk_nm,c.mock_meta->>'risk') AS risk_nm,
       COALESCE(e.conf, (c.mock_meta->>'conf')::int) AS conf,
       COALESCE((c.mock_meta->>'low_item'), NULL) AS low_item,
       (e.call_id IS NOT NULL) AS ai_done
FROM tb_call c
LEFT JOIN tb_ai_eval e ON e.call_id = c.call_id
LEFT JOIN tb_qa_review q ON q.call_id = c.call_id
WHERE q.call_id IS NULL AND c.call_type <> 'LIVE';
COMMENT ON VIEW v_review_queue IS '검증 대기 화면';

-- 팀 현황: 팀별 상담사 수, QA(합산), 실제 분석 콜 수
CREATE VIEW v_team_stat AS
SELECT t.team_id, t.team_nm, t.center_id, COUNT(q.agent_id) AS agent_cnt,
       ROUND(AVG(q.qa_blend),2) AS qa_avg, ROUND(AVG(q.conv_rate),2) AS conv_avg, SUM(q.real_n) AS real_calls
FROM tb_team t LEFT JOIN v_agent_qa q ON q.team_id = t.team_id
GROUP BY t.team_id, t.team_nm, t.center_id;
COMMENT ON VIEW v_team_stat IS '팀 현황/대시보드';
