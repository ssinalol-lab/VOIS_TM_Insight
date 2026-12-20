package com.powervoice.vois.web;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/** 대시보드/스코어. 목업 콜(MOCK)은 표시값, 실제 분석 콜은 AI 평가 결과를 더해서 보여 준다. */
@RestController
@RequestMapping("/api/v1")
public class DashboardController {
    private final JdbcTemplate jdbc;
    public DashboardController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @GetMapping("/dashboard")
    public Map<String, Object> dashboard(@RequestParam(required = false) String centerId, @RequestParam(required = false) String teamId) {
        String w = " FROM tb_call c JOIN tb_agent a ON a.agent_id = c.agent_id JOIN tb_team t ON t.team_id = a.team_id WHERE c.call_type <> 'LIVE' AND (?::text IS NULL OR t.center_id = ?) AND (?::text IS NULL OR t.team_id = ?)";
        Object[] p = {centerId, centerId, teamId, teamId};
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("kpi", jdbc.queryForMap("SELECT COUNT(*) calls, COUNT(*) FILTER (WHERE c.call_type='SUB') sub, COUNT(*) FILTER (WHERE c.call_type='NONSUB') nonsub, " +
                "COUNT(*) FILTER (WHERE COALESCE(c.risk_nm, c.mock_meta->>'risk') IS NOT NULL) risk, COUNT(*) FILTER (WHERE c.data_src <> 'MOCK' AND c.score IS NOT NULL) real_eval, " +
                "ROUND(AVG(COALESCE(c.score, (c.mock_meta->>'score')::numeric)),1) avg_score, COUNT(*) FILTER (WHERE c.elder_yn) elder" + w, p));
        o.put("risks", jdbc.queryForList("SELECT c.call_id, c.data_src, a.display_nm agent_nm, t.team_nm, COALESCE(c.risk_nm, c.mock_meta->>'risk') risk_nm, COALESCE(c.score, (c.mock_meta->>'score')::numeric) score, c.call_start_at" + w +
                " AND COALESCE(c.risk_nm, c.mock_meta->>'risk') IS NOT NULL ORDER BY (c.data_src <> 'MOCK') DESC, c.call_start_at DESC LIMIT 15", p));
        o.put("riskTop", jdbc.queryForList("SELECT COALESCE(c.risk_nm, c.mock_meta->>'risk') risk_nm, COUNT(*) n" + w + " AND COALESCE(c.risk_nm, c.mock_meta->>'risk') IS NOT NULL GROUP BY 1 ORDER BY 2 DESC LIMIT 8", p));
        o.put("dist", jdbc.queryForList("SELECT width_bucket(COALESCE(c.score, (c.mock_meta->>'score')::numeric), 50, 100, 5) b, COUNT(*) n" + w + " AND COALESCE(c.score, (c.mock_meta->>'score')::numeric) IS NOT NULL GROUP BY 1 ORDER BY 1", p));
        o.put("teams", jdbc.queryForList("SELECT s.*, c.center_nm FROM v_team_stat s JOIN tb_center c ON c.center_id = s.center_id WHERE (?::text IS NULL OR s.center_id = ?) ORDER BY s.team_id", centerId, centerId));
        o.put("pipeline", jdbc.queryForList("SELECT status, COUNT(*) n FROM tb_ingest_job GROUP BY status"));
        return o;
    }

    /** 상담사 스코어: QA(목업 기준 + 실제 AI 합산), 전환율, 철회율, 유지율, 미청약 후속 계약율, 효율 점수 */
    @GetMapping("/scores")
    public List<Map<String, Object>> scores(@RequestParam(required = false) String centerId, @RequestParam(required = false) String teamId) {
        return jdbc.queryForList("SELECT q.*, a.display_nm agent_nm, t.team_nm, t.center_id, c.center_nm FROM v_agent_qa q JOIN tb_agent a ON a.agent_id = q.agent_id JOIN tb_team t ON t.team_id = a.team_id " +
                "JOIN tb_center c ON c.center_id = t.center_id WHERE (?::text IS NULL OR t.center_id = ?) AND (?::text IS NULL OR t.team_id = ?) ORDER BY q.eff_score DESC NULLS LAST", centerId, centerId, teamId, teamId);
    }

    @GetMapping("/audit")
    public List<Map<String, Object>> audit(@RequestParam(defaultValue = "100") int limit) {
        return jdbc.queryForList("SELECT at, user_id, role_cd, action, target FROM tb_audit_log ORDER BY audit_id DESC LIMIT ?", Math.min(limit, 500));
    }
}
