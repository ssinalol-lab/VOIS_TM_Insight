-- 평가 기준/필수 안내/표준 스크립트 버전 관리 (초안 → 승인 요청 → 승인/게시 또는 반려)
-- 버전 묶음 하나 = 청약/미청약 평가 기준 + 실시간 필수 안내 + 상품별 표준 스크립트.
-- 편집 중 내용은 doc(jsonb)에 두고, 게시할 때 tb_rubric_*(SALE-{ver}, TM-{ver}), tb_must_rule, tb_script_section 에 반영한다.
-- 이미 평가된 콜은 tb_ai_eval.rubric_id 로 평가 당시 기준을 계속 가리키므로 점수가 바뀌지 않는다.
CREATE TABLE tb_rubric_set (
  set_id varchar(30) NOT NULL,
  ver varchar(20) NOT NULL,
  set_nm varchar(200) NOT NULL,
  status varchar(10) NOT NULL DEFAULT 'DRAFT',
  base_ver varchar(20),
  note text,
  doc jsonb NOT NULL,
  created_by varchar(50) NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  req_by varchar(50),
  req_at timestamptz,
  approver varchar(50),
  decided_by varchar(50),
  decided_at timestamptz,
  published_at timestamptz,
  reject_reason text,
  sale_rid varchar(30),
  tm_rid varchar(30),
  CONSTRAINT pk_rubric_set PRIMARY KEY (set_id),
  CONSTRAINT uq_rubric_set_ver UNIQUE (ver),
  CONSTRAINT ck_rubric_set_status CHECK (status IN ('DRAFT', 'PENDING', 'ACTIVE', 'REJECTED', 'ARCHIVED'))
);
COMMENT ON TABLE tb_rubric_set IS '평가 기준 버전 묶음 (평가 기준 + 필수 안내 + 표준 스크립트)';
COMMENT ON COLUMN tb_rubric_set.status IS 'DRAFT 초안 / PENDING 승인 대기 / ACTIVE 게시 / REJECTED 반려 / ARCHIVED 보관';
COMMENT ON COLUMN tb_rubric_set.doc IS '{sale:[{id,n,b,crit,c:[{id,l,p}]}], tm:[...], must:[{id,n,prod,p}], scripts:[{sid,nm,prod,sec:[{t,d,x}]}]}';
COMMENT ON COLUMN tb_rubric_set.approver IS '승인자 (QA 팀장 / 컴플라이언스 팀장)';
CREATE INDEX ix_rubric_set_status ON tb_rubric_set (status);

-- 실시간 상담 필수 안내 규칙 (게시된 버전 내용). 상담사 발화에 pattern(정규식)이 나오면 안내함.
CREATE TABLE tb_must_rule (
  rule_id varchar(20) NOT NULL,
  seq smallint NOT NULL,
  rule_nm varchar(100) NOT NULL,
  prod_cd varchar(20),
  pattern varchar(500) NOT NULL,
  set_ver varchar(20),
  CONSTRAINT pk_must_rule PRIMARY KEY (rule_id)
);
COMMENT ON TABLE tb_must_rule IS '실시간 필수 안내 규칙 (prod_cd NULL = 모든 상품)';
INSERT INTO tb_must_rule (rule_id, seq, rule_nm, prod_cd, pattern, set_ver) VALUES
  ('REC', 1, '통화 녹음 고지', NULL, '녹음|녹취', 'v2026.12'),
  ('INTRO', 2, '회사/상담사 소개', NULL, 'AIG|에이아이지', 'v2026.12'),
  ('ID', 3, '본인 확인', NULL, '본인|생년월일', 'v2026.12'),
  ('WAIT', 4, '면책/감액 기간 안내', 'cancer', '90일|면책|감액', 'v2026.12'),
  ('WD', 5, '청약 철회 안내', NULL, '철회', 'v2026.12');
