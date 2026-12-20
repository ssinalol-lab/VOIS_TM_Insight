package com.powervoice.vois.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.powervoice.vois.ingest.IngestException;
import com.powervoice.vois.pipeline.QaService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * 재평가 요청: 상담사가 본인 콜의 감점 체크 포인트에 이의 → 팀장 재평가(기한 3일) → 반려 시 상담사 1회 QA 재평가(기한 5일, 최종).
 * 반영되면 평가자 조정(src APPEAL)으로 점수를 다시 계산하고 AI 원판정은 보존한다. 규칙은 tb_setting appeal.rules.
 * 평가 확인(이의 없음)도 여기서 기록한다.
 */
@RestController
@RequestMapping("/api/v1")
public class AppealController {
    private static final Set<String> V = Set.of("Y", "P", "N", "NA");
    private final JdbcTemplate jdbc;
    private final QaService qa;
    private final ObjectMapper om;
    public AppealController(JdbcTemplate jdbc, QaService qa, ObjectMapper om) { this.jdbc = jdbc; this.qa = qa; this.om = om; }

    JsonNode rules() {
        try { return om.readTree(jdbc.queryForObject("SELECT setting_val::text FROM tb_setting WHERE setting_key = 'appeal.rules'", String.class)); }
        catch (Exception e) { return om.createObjectNode().put("window_days", 7).put("max_per_call", 3).put("lead_days", 3).put("qa_days", 5); }
    }

    @GetMapping("/appeals")
    public List<Map<String, Object>> list(@RequestParam(required = false) String agentId, @RequestParam(required = false) String teamId, @RequestParam(required = false) String stage) {
        return jdbc.queryForList("SELECT p.*, p.evidence::text ev, a.display_nm agent_nm, t.team_nm, k.check_nm, i.item_nm FROM tb_appeal p JOIN tb_agent a ON a.agent_id = p.agent_id JOIN tb_team t ON t.team_id = a.team_id " +
                "JOIN tb_ai_eval e ON e.call_id = p.call_id LEFT JOIN tb_rubric_check k ON k.rubric_id = e.rubric_id AND k.item_id = p.item_id AND k.check_id = p.check_id " +
                "LEFT JOIN tb_rubric_item i ON i.rubric_id = e.rubric_id AND i.item_id = p.item_id " +
                "WHERE (?::text IS NULL OR p.agent_id = ?) AND (?::text IS NULL OR a.team_id = ?) AND (?::text IS NULL OR p.stage = ?) ORDER BY p.created_at DESC",
                agentId, agentId, teamId, teamId, stage, stage).stream().map(r -> { Map<String, Object> m = new LinkedHashMap<>(r); m.remove("evidence"); return m; }).toList();
    }

    /** 상담사 재평가 요청 */
    @PostMapping("/appeals")
    @Transactional
    public Map<String, Object> create(@RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role, @RequestBody Map<String, Object> b) {
        Hdr.need(role, Set.of("AGENT"), "상담사만 재평가를 요청할 수 있습니다.");
        String callId = Hdr.req(b.get("callId"), "콜이 없습니다."), item = Hdr.req(b.get("itemId"), "항목이 없습니다."), chk = Hdr.req(b.get("checkId"), "체크 포인트가 없습니다.");
        String want = Hdr.req(b.get("want"), "요청 판정을 고르세요."), reason = Hdr.req(b.get("reason"), "이의 사유를 입력하세요.");
        if (!Set.of("Y", "P").contains(want)) throw new IngestException(400, "요청 판정은 이행/부분 중 하나입니다.");
        String agent = jdbc.queryForObject("SELECT agent_id FROM tb_app_user WHERE user_id = ?", String.class, user);
        Map<String, Object> c = jdbc.queryForMap("SELECT c.agent_id, e.evaluated_at FROM tb_call c JOIN tb_ai_eval e ON e.call_id = c.call_id WHERE c.call_id = ?", callId);
        if (!Objects.equals(agent, c.get("agent_id"))) throw new IngestException(403, "본인 콜만 요청할 수 있습니다.");
        JsonNode R = rules();
        if (jdbc.queryForObject("SELECT ?::timestamptz + make_interval(days => ?) < now()", Boolean.class, c.get("evaluated_at"), R.path("window_days").asInt(7)))
            throw new IngestException(409, "이의 기한(평가 후 " + R.path("window_days").asInt(7) + "일)이 지났습니다.");
        if (jdbc.queryForObject("SELECT COUNT(*) FROM tb_eval_ack WHERE call_id = ? AND agent_id = ?", Integer.class, callId, agent) > 0) throw new IngestException(409, "평가를 이미 확인(이의 없음)한 콜입니다.");
        if (jdbc.queryForObject("SELECT COUNT(*) FROM tb_appeal WHERE call_id = ?", Integer.class, callId) >= R.path("max_per_call").asInt(3)) throw new IngestException(409, "콜당 최대 " + R.path("max_per_call").asInt(3) + "건까지 요청할 수 있습니다.");
        if (jdbc.queryForObject("SELECT COUNT(*) FROM tb_appeal WHERE call_id = ? AND item_id = ? AND check_id = ?", Integer.class, callId, item, chk) > 0) throw new IngestException(409, "이미 요청한 체크 포인트입니다.");
        String cur = jdbc.queryForObject("SELECT COALESCE((SELECT to_verdict FROM tb_qa_adjust d WHERE d.call_id = x.call_id AND d.item_id = x.item_id AND d.check_id = x.check_id AND d.current_yn LIMIT 1), x.verdict) FROM tb_ai_eval_check x WHERE call_id = ? AND item_id = ? AND check_id = ?", String.class, callId, item, chk);
        String id = "AP-" + UUID.randomUUID().toString().substring(0, 8);
        List<Integer> ev = new ArrayList<>(); if (b.get("evidence") instanceof List<?> l) for (Object o : l) ev.add(((Number) o).intValue());
        jdbc.update(con -> {
            var ps = con.prepareStatement("INSERT INTO tb_appeal (appeal_id, call_id, agent_id, item_id, check_id, ai_verdict, want_verdict, reason, evidence, stage, due_at) VALUES (?,?,?,?,?,?,?,?,?, '팀장 재평가', now() + make_interval(days => ?))");
            ps.setString(1, id); ps.setString(2, callId); ps.setString(3, agent); ps.setString(4, item); ps.setString(5, chk); ps.setString(6, cur); ps.setString(7, want); ps.setString(8, reason);
            ps.setArray(9, con.createArrayOf("integer", ev.toArray(new Integer[0]))); ps.setInt(10, R.path("lead_days").asInt(3)); return ps;
        });
        hist(id, "요청", reason, user);
        Hdr.audit(jdbc, user, role, "재평가 요청", id + " " + callId + " " + item + "/" + chk);
        return Map.of("appealId", id, "stage", "팀장 재평가");
    }

    /** 팀장 재평가(1차) / QA 재평가(2차, 최종). apply=true면 판정을 조정으로 반영 */
    @PostMapping("/appeals/{id}/decide")
    @Transactional
    public Map<String, Object> decide(@PathVariable String id, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role, @RequestBody Map<String, Object> b) {
        Map<String, Object> a = jdbc.queryForMap("SELECT * FROM tb_appeal WHERE appeal_id = ?", id);
        String stage = (String) a.get("stage");
        String verdict = Hdr.req(b.get("verdict"), "판정을 고르세요."), memo = Hdr.req(b.get("memo"), "의견을 입력하세요.");
        if (!V.contains(verdict)) throw new IngestException(400, "판정은 Y/P/N/NA 중 하나입니다.");
        boolean changed = !verdict.equals(a.get("ai_verdict"));
        if ("팀장 재평가".equals(stage)) {
            Hdr.need(role, Set.of("LEADER", "CENTER"), "팀장/센터장만 1차 재평가를 합니다.");
            jdbc.update("UPDATE tb_appeal SET lead_verdict = ?, lead_memo = ?, lead_by = ?, lead_at = now(), stage = ?, final_yn = ? WHERE appeal_id = ?", verdict, memo, user, changed ? "반영" : "반려", changed, id);
        } else if ("QA 재평가".equals(stage)) {
            Hdr.need(role, Set.of("QA"), "QA 관리자만 2차 재평가를 합니다.");
            jdbc.update("UPDATE tb_appeal SET qa_memo = ?, qa_by = ?, stage = ?, final_yn = true, lead_verdict = COALESCE(lead_verdict, ?) WHERE appeal_id = ?", memo, user, changed ? "반영" : "최종 반려", verdict, id);
        } else throw new IngestException(409, "처리할 단계가 아닙니다: " + stage);
        Double score = null;
        if (changed) score = qa.adjust((String) a.get("call_id"), (String) a.get("item_id"), (String) a.get("check_id"), verdict, "재평가 반영: " + memo, "APPEAL", id, user);
        hist(id, stage + (changed ? " 반영" : " 원판정 유지"), memo, user);
        Hdr.audit(jdbc, user, role, stage, id + " → " + verdict);
        Map<String, Object> o = new LinkedHashMap<>(); o.put("appealId", id); o.put("changed", changed); o.put("score", score);
        return o;
    }

    /** 팀장 반려 후 상담사가 QA 2차 재평가 요청 (1회) */
    @PostMapping("/appeals/{id}/escalate")
    public Map<String, Object> escalate(@PathVariable String id, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role, @RequestBody Map<String, Object> b) {
        Hdr.need(role, Set.of("AGENT"), "상담사만 요청할 수 있습니다.");
        String reason = Hdr.req(b.get("reason"), "추가 사유를 입력하세요.");
        int n = jdbc.update("UPDATE tb_appeal SET stage = 'QA 재평가', lv2_reason = ?, due_at = now() + make_interval(days => ?) WHERE appeal_id = ? AND stage = '반려' AND lv2_reason IS NULL", reason, rules().path("qa_days").asInt(5), id);
        if (n == 0) throw new IngestException(409, "팀장이 반려한 요청만 한 번 더 요청할 수 있습니다.");
        hist(id, "QA 재평가 요청", reason, user);
        Hdr.audit(jdbc, user, role, "QA 재평가 요청", id);
        return Map.of("appealId", id, "stage", "QA 재평가");
    }

    /** 평가 확인 (이의 없음) */
    @PostMapping("/calls/{callId}/ack")
    public Map<String, Object> evalAck(@PathVariable String callId, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role) {
        String agent = jdbc.queryForObject("SELECT agent_id FROM tb_app_user WHERE user_id = ?", String.class, user);
        jdbc.update("INSERT INTO tb_eval_ack (call_id, agent_id, ack_type) VALUES (?,?, 'MANUAL') ON CONFLICT DO NOTHING", callId, agent);
        Hdr.audit(jdbc, user, role, "평가 확인(이의 없음)", callId);
        return Map.of("callId", callId, "ack", true);
    }

    @GetMapping("/appeals/{id}/hist")
    public List<Map<String, Object>> histList(@PathVariable String id) { return jdbc.queryForList("SELECT action, memo, acted_by, acted_at FROM tb_appeal_hist WHERE appeal_id = ? ORDER BY hist_id", id); }

    private void hist(String id, String action, String memo, String user) {
        jdbc.update("INSERT INTO tb_appeal_hist (appeal_id, action, memo, acted_by) VALUES (?,?,?,?)", id, action, memo, user);
    }
}
