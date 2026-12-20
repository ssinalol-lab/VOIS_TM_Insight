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
