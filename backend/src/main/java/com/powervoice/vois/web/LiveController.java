package com.powervoice.vois.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.powervoice.vois.ai.AiService;
import com.powervoice.vois.ingest.IngestException;
import com.powervoice.vois.pipeline.QaService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.regex.Pattern;

/**
 * 실시간 상담 가이드 (2단계). 구축 시 실시간 STT(WebSocket) 발화가 들어오는 자리에, 지금은 통화 중 콜(LIVE)의 전사를 순서대로 흘려 보낸다.
 * 규칙 점검(금지어, 필수 안내)은 규칙으로, 추천 지식/추천 멘트는 AI로. 감독자 알림은 tb_live_alert. 통화 종료 시 AI QA.
 */
@RestController
@RequestMapping("/api/v1")
public class LiveController {
    /** 필수 안내 규칙 (상품 null = 모든 상품) */
    record Must(String id, String nm, String prod, Pattern p) {}
    static final List<Must> MUST = List.of(
            new Must("REC", "통화 녹음 고지", null, Pattern.compile("녹음|녹취")),
            new Must("INTRO", "회사/상담사 소개", null, Pattern.compile("AIG|에이아이지")),
            new Must("ID", "본인 확인", null, Pattern.compile("본인|생년월일")),
            new Must("WAIT", "면책/감액 기간 안내", "cancer", Pattern.compile("90일|면책|감액")),
            new Must("WD", "청약 철회 안내", null, Pattern.compile("철회")));
    private final JdbcTemplate jdbc;
    private final AiService ai;
    private final QaService qa;
    private final ObjectMapper om;
    public LiveController(JdbcTemplate jdbc, AiService ai, QaService qa, ObjectMapper om) { this.jdbc = jdbc; this.ai = ai; this.qa = qa; this.om = om; }

    @GetMapping("/live")
    public List<Map<String, Object>> live() {
        return jdbc.queryForList("SELECT c.call_id, c.agent_id, a.display_nm agent_nm, t.team_nm, p.prod_nm, c.call_start_at, (SELECT COUNT(*) FROM tb_live_alert l WHERE l.call_id = c.call_id AND l.status = 'OPEN') alerts " +
                "FROM tb_call c JOIN tb_agent a ON a.agent_id = c.agent_id JOIN tb_team t ON t.team_id = a.team_id LEFT JOIN tb_product p ON p.prod_cd = c.prod_cd WHERE c.call_type = 'LIVE'");
    }

    /** 발화 upto 번까지 규칙 점검 → 알림 저장 */
    @PostMapping("/live/{callId}/check")
    public Map<String, Object> check(@PathVariable String callId, @RequestBody Map<String, Integer> b) {
        int upto = b.getOrDefault("upto", 0);
        String prod = jdbc.queryForObject("SELECT prod_cd FROM tb_call WHERE call_id = ?", String.class, callId);
        List<Map<String, Object>> u = jdbc.queryForList("SELECT seq, speaker, text_masked FROM tb_utterance WHERE call_id = ? AND seq <= ? ORDER BY seq", callId, upto);
        List<String> bans = jdbc.queryForList("SELECT word FROM tb_banword WHERE status = '운영'", String.class);
        List<Map<String, Object>> must = new ArrayList<>();
        for (Must m : MUST) {
            if (m.prod() != null && !m.prod().equals(prod)) continue;
            Integer at = null;
            for (Map<String, Object> x : u) if ("AGENT".equals(x.get("speaker")) && m.p().matcher((String) x.get("text_masked")).find()) { at = (Integer) x.get("seq"); break; }
            Map<String, Object> r = new LinkedHashMap<>(); r.put("id", m.id()); r.put("nm", m.nm()); r.put("done", at != null); r.put("seq", at); must.add(r);
        }
        for (Map<String, Object> x : u) {
            if (!"AGENT".equals(x.get("speaker"))) continue;
            for (String w : bans) if (((String) x.get("text_masked")).contains(w))
                alert(callId, "BANWORD", "금지어 '" + w + "' 사용", (Integer) x.get("seq"));
        }
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("must", must);
        o.put("alerts", jdbc.queryForList("SELECT alert_id, kind, msg, utt_seq, status, created_at FROM tb_live_alert WHERE call_id = ? ORDER BY created_at", callId));
        return o;
    }

    /** AI 추천: 지금까지 대화 → 추천 지식(KMS id), 추천 멘트, 주의 */
    @PostMapping("/live/{callId}/assist")
    public JsonNode assist(@PathVariable String callId, @RequestBody Map<String, Integer> b) throws Exception {
        int upto = b.getOrDefault("upto", 0);
        String prod = jdbc.queryForObject("SELECT prod_cd FROM tb_call WHERE call_id = ?", String.class, callId);
        List<Map<String, Object>> u = jdbc.queryForList("SELECT seq, speaker, text_masked FROM tb_utterance WHERE call_id = ? AND seq <= ? ORDER BY seq DESC LIMIT 12", callId, upto);
        Collections.reverse(u);
        List<Map<String, Object>> kms = jdbc.queryForList("SELECT kms_id, title, src_type, left(body, 160) body FROM tb_kms_doc WHERE prod_cd = ? OR prod_cd IS NULL", prod);
        String p = "[용도] 실시간 상담 추천\nAIG손해보험 TM 상담사를 실시간으로 돕는다. 최근 대화와 지식 목록을 보고 지금 필요한 지식과 멘트를 고른다. 지식 목록에 없는 내용은 지어내지 않는다.\n" +
                "최근 대화: " + om.writeValueAsString(u) + "\n지식 목록: " + om.writeValueAsString(kms) +
                "\n출력 형식: {\"kms\":[\"지식 ID\"],\"say\":\"추천 멘트 한두 문장\",\"warn\":\"주의할 점(없으면 빈 문자열)\",\"emotion\":\"고객 감정 긍정|보통|부정\"}";
        JsonNode r = ai.json("LIVE", callId, p);
        if (!r.path("warn").asText("").isBlank()) alert(callId, "AI_WARN", r.path("warn").asText(), upto);
        return r;
    }

    @GetMapping("/kms")
    public List<Map<String, Object>> kms(@RequestParam(defaultValue = "") String q, @RequestParam(required = false) String prodCd) {
        return jdbc.queryForList("SELECT kms_id, title, src_type, prod_cd, body FROM tb_kms_doc WHERE (?::text IS NULL OR prod_cd = ? OR prod_cd IS NULL) AND (title ILIKE ? OR body ILIKE ?) ORDER BY kms_id LIMIT 20",
                prodCd, prodCd, "%" + q + "%", "%" + q + "%");
    }

    /** 감독자 알림 확인 */
    @PostMapping("/live/alerts/{alertId}/close")
    public Map<String, Object> close(@PathVariable String alertId) { jdbc.update("UPDATE tb_live_alert SET status = 'CLOSED' WHERE alert_id = ?", alertId); return Map.of("alertId", alertId); }

    /** 통화 종료 → 청약 콜로 전환 후 AI QA */
    @PostMapping("/live/{callId}/end")
    public Map<String, Object> end(@PathVariable String callId, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role, @RequestBody Map<String, String> b) throws Exception {
        String type = "NONSUB".equals(b.get("callType")) ? "NONSUB" : "SUB";
        if (jdbc.update("UPDATE tb_call SET call_type = ?, status = 'STT', updated_at = now() WHERE call_id = ? AND call_type = 'LIVE'", type, callId) == 0) throw new IngestException(409, "통화 중 콜이 아닙니다.");
        Hdr.audit(jdbc, user, role, "통화 종료", callId);
        try { return Map.of("callId", callId, "score", qa.evaluate(callId)); }
        catch (Exception e) { return Map.of("callId", callId, "error", "AI QA 실패: " + e.getMessage()); }
    }

    /** 시연 초기화: 다시 통화 중으로 (QA/시스템 관리자) */
    @PostMapping("/live/{callId}/reset")
    public Map<String, Object> reset(@PathVariable String callId, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role) {
        Hdr.need(role, Set.of("QA", "SYSADMIN"), "QA/시스템 관리자만 초기화합니다.");
        if (!callId.startsWith("LIVE-")) throw new IngestException(400, "시연용 통화 중 콜만 초기화합니다.");
        jdbc.update("DELETE FROM tb_ai_eval WHERE call_id = ?", callId);
        jdbc.update("DELETE FROM tb_qa_adjust WHERE call_id = ?", callId);
        jdbc.update("DELETE FROM tb_live_alert WHERE call_id = ?", callId);
        jdbc.update("UPDATE tb_call SET call_type = 'LIVE', status = 'RECEIVED', score = NULL, risk_nm = NULL WHERE call_id = ?", callId);
        Hdr.audit(jdbc, user, role, "실시간 시연 초기화", callId);
        return Map.of("callId", callId);
    }

    private void alert(String callId, String kind, String msg, int seq) {
        jdbc.update("INSERT INTO tb_live_alert (alert_id, call_id, kind, msg, utt_seq, status) SELECT ?, ?, ?, ?, ?, 'OPEN' WHERE NOT EXISTS (SELECT 1 FROM tb_live_alert WHERE call_id = ? AND kind = ? AND utt_seq = ?)",
                "LA-" + UUID.randomUUID().toString().substring(0, 8), callId, kind, msg, seq, callId, kind, seq);
    }
}
