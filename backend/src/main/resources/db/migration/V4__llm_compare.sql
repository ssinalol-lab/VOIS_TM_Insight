-- 엔진 비교 (Claude vs 구축형 자체 LLM 등): 같은 콜을 두 엔진으로 판정해 체크 포인트 일치율/점수 차이를 기록. AI 평가 결과(tb_ai_eval)는 바꾸지 않는다.
CREATE TABLE tb_llm_compare (
  run_id      varchar(40) PRIMARY KEY,
  engine_a    varchar(60) NOT NULL,
  engine_b    varchar(60) NOT NULL,
  split_a     boolean NOT NULL DEFAULT false,
  split_b     boolean NOT NULL DEFAULT false,
  call_ids    text[] NOT NULL,
  status      varchar(10) NOT NULL DEFAULT 'RUNNING',
  summary     jsonb,
  detail      jsonb,
  created_by  varchar(50),
  created_at  timestamptz NOT NULL DEFAULT now(),
  done_at     timestamptz
);
COMMENT ON TABLE tb_llm_compare IS 'LLM 엔진 비교 실행 (판정 일치율, 점수 차이, 확정 판정 대비 일치율)';
COMMENT ON COLUMN tb_llm_compare.status IS 'RUNNING / DONE / FAILED';
COMMENT ON COLUMN tb_llm_compare.summary IS '{agree_rate, crit_agree_rate, score_mae, gold_rate_a, gold_rate_b, calls}';
COMMENT ON COLUMN tb_llm_compare.detail IS '콜별 [{call_id, score_a, score_b, agree, total, diffs[], err_a, err_b}]';
