package com.powervoice.vois.pipeline;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 엔진 비교: 같은 콜을 엔진 A/B로 판정 → 체크 포인트 일치율, 중대 항목 일치율, 점수 차이.
 * 검증 확정된 콜은 사람이 확정한 판정(조정 반영)을 정답으로 두고 엔진별 정답 일치율도 계산한다.
 * 비교 결과는 tb_llm_compare 에만 남고 tb_ai_eval 은 바꾸지 않는다.
 */
@Service
public class LlmCompareService {
    private static final Map<String, Double> W = Map.of("Y", 1.0, "P", 0.5, "N", 0.0, "NA", 1.0);
    private final JdbcTemplate jdbc;
    private final QaService qa;
    private final LlmConfig.LlmRegistry reg;
    private final ObjectMapper om;
    private final ExecutorService ex = Executors.newSingleThreadExecutor();

    public LlmCompareService(JdbcTemplate jdbc, QaService qa, LlmConfig.LlmRegistry reg, ObjectMapper om) { this.jdbc = jdbc; this.qa = qa; this.reg = reg; this.om = om; }

    public Set<String> engines() { return reg.clients().keySet(); }

    public String start(List<String> callIds, String a, String b, boolean splitA, boolean splitB, String user) {
        LlmClient ca = reg.get(a), cb = reg.get(b);
        if (ca == null || cb == null) throw new IllegalArgumentException("설정되지 않은 엔진입니다. 사용 가능: " + engines());
        String id = "CMP-" + UUID.randomUUID().toString().substring(0, 8);
        jdbc.update(con -> {
            var ps = con.prepareStatement("INSERT INTO tb_llm_compare (run_id, engine_a, engine_b, split_a, split_b, call_ids, created_by) VALUES (?,?,?,?,?,?,?)");
            ps.setString(1, id); ps.setString(2, a + " " + ca.model()); ps.setString(3, b + " " + cb.model()); ps.setBoolean(4, splitA); ps.setBoolean(5, splitB);
            ps.setArray(6, con.createArrayOf("text", callIds.toArray(new String[0]))); ps.setString(7, user); return ps;
        });
        ex.submit(() -> run(id, callIds, ca, cb, splitA, splitB));
        return id;
    }

    void run(String id, List<String> callIds, LlmClient ca, LlmClient cb, boolean splitA, boolean splitB) {
        ArrayNode det = om.createArrayNode();
        int agree = 0, total = 0, cAgree = 0, cTotal = 0, gA = 0, gB = 0, gT = 0; double mae = 0; int scored = 0;
        try {
            for (String callId : callIds) {
                ObjectNode d = det.addObject().put("call_id", callId);
                String rid = qa.rubricIdFor(jdbc.queryForObject("SELECT call_type FROM tb_call WHERE call_id = ?", String.class, callId));
                List<QaService.Item> R = qa.rubric(rid);
                Map<String, String> va = null, vb = null;
                try { va = verdicts(qa.infer(ca, callId, splitA), R); } catch (Exception e) { d.put("err_a", String.valueOf(e.getMessage())); }
                try { vb = verdicts(qa.infer(cb, callId, splitB), R); } catch (Exception e) { d.put("err_b", String.valueOf(e.getMessage())); }
                Map<String, String> gold = gold(callId);
                if (va != null) d.put("score_a", score(va, R));
                if (vb != null) d.put("score_b", score(vb, R));
                if (va == null || vb == null) continue;
                ArrayNode diffs = d.putArray("diffs"); int ag = 0, n = 0;
                for (QaService.Item i : R) for (QaService.Check k : i.checks()) {
                    String key = i.id() + ":" + k.id(); String x = va.get(key), y = vb.get(key);
                    n++; if (Objects.equals(x, y)) ag++; else diffs.addObject().put("item", i.nm()).put("check", k.nm()).put("a", x).put("b", y).put("crit", i.crit());
                    if (i.crit()) { cTotal++; if (Objects.equals(x, y)) cAgree++; }
                    if (gold != null) { gT++; if (Objects.equals(gold.get(key), x)) gA++; if (Objects.equals(gold.get(key), y)) gB++; }
                }
                d.put("agree", ag).put("total", n).put("gold", gold != null);
                agree += ag; total += n; mae += Math.abs(score(va, R) - score(vb, R)); scored++;
            }
            ObjectNode s = om.createObjectNode().put("calls", callIds.size()).put("compared", scored)
                    .put("agree_rate", total == 0 ? 0 : round(100.0 * agree / total)).put("crit_agree_rate", cTotal == 0 ? 0 : round(100.0 * cAgree / cTotal))
                    .put("score_mae", scored == 0 ? 0 : round(mae / scored));
            if (gT > 0) s.put("gold_rate_a", round(100.0 * gA / gT)).put("gold_rate_b", round(100.0 * gB / gT)).put("gold_checks", gT);
            jdbc.update("UPDATE tb_llm_compare SET status = 'DONE', summary = ?::jsonb, detail = ?::jsonb, done_at = now() WHERE run_id = ?", om.writeValueAsString(s), om.writeValueAsString(det), id);
        } catch (Exception e) {
            jdbc.update("UPDATE tb_llm_compare SET status = 'FAILED', summary = jsonb_build_object('error', ?::text), done_at = now() WHERE run_id = ?", String.valueOf(e.getMessage()), id);
        }
    }

    Map<String, String> verdicts(JsonNode L, List<QaService.Item> R) {
        Map<String, String> m = new HashMap<>();
        for (QaService.Item i : R) {
            JsonNode y = QaService.find(L.path("items"), i.id());
            for (QaService.Check k : i.checks()) { String v = QaService.find(y.path("checks"), k.id()).path("v").asText("N"); m.put(i.id() + ":" + k.id(), W.containsKey(v) ? v : "N"); }
        }
        return m;
    }
    static double score(Map<String, String> v, List<QaService.Item> R) {
        double t = 0; for (QaService.Item i : R) for (QaService.Check k : i.checks()) t += k.pts() * W.getOrDefault(v.get(i.id() + ":" + k.id()), 0.0);
        return round(t);
    }
    /** 검증 확정 콜의 사람 확정 판정 (조정 반영) */
    Map<String, String> gold(String callId) {
        if (jdbc.queryForObject("SELECT COUNT(*) FROM tb_qa_review WHERE call_id = ?", Integer.class, callId) == 0) return null;
        Map<String, String> m = new HashMap<>();
        jdbc.query("SELECT x.item_id, x.check_id, COALESCE(d.to_verdict, x.verdict) FROM tb_ai_eval_check x LEFT JOIN tb_qa_adjust d ON d.call_id = x.call_id AND d.item_id = x.item_id AND d.check_id = x.check_id AND d.current_yn WHERE x.call_id = ?",
                rs -> { m.put(rs.getString(1) + ":" + rs.getString(2), rs.getString(3)); }, callId);
        return m;
    }
    private static double round(double v) { return Math.round(v * 10) / 10.0; }
}
