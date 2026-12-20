package com.powervoice.vois.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.powervoice.vois.ai.AiService;
import com.powervoice.vois.ingest.IngestException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.*;

/**
 * 데일리 코칭 (상담사별, 전날까지의 AI 평가 결과 기준) + AI Tutor (롤플레이: 시나리오 생성 → 고객 역할 대화 → 평가).
 * 승인된 우수 사례(tb_kdb_case APPROVED)는 Tutor 시나리오 근거로 들어간다.
 */
@RestController
@RequestMapping("/api/v1")
public class CoachingController {
    private final JdbcTemplate jdbc;
    private final AiService ai;
    private final ObjectMapper om;
    public CoachingController(JdbcTemplate jdbc, AiService ai, ObjectMapper om) { this.jdbc = jdbc; this.ai = ai; this.om = om; }

    // ---------- 데일리 코칭 ----------
    @GetMapping("/coaching/daily/{agentId}")
    public Map<String, Object> daily(@PathVariable String agentId) {
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("today", Hdr.today().toString());
        o.put("latest", jdbc.queryForList("SELECT coach_dt, basis::text basis, content::text content, ack_at, created_at FROM tb_daily_coaching WHERE agent_id = ? ORDER BY coach_dt DESC LIMIT 7", agentId));
        o.put("basisPreview", basis(agentId, Hdr.today()));
        return o;
    }

    /** 오늘의 코칭 만들기 (팀장/센터장/QA, 또는 상담사 본인) */
    @PostMapping("/coaching/daily/{agentId}")
    public Map<String, Object> makeDaily(@PathVariable String agentId, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role) throws Exception {
        LocalDate dt = Hdr.today();
        Map<String, Object> b = basis(agentId, dt);
        if (((Number) b.get("calls")).intValue() == 0) throw new IngestException(409, "전날까지 AI 평가된 콜이 없습니다. 오늘 콜은 내일 코칭에 반영됩니다.");
        String p = "[용도] 데일리 코칭\n너는 AIG손해보험 TM 센터의 QA 코치다. 아래는 상담사 한 명의 전날까지 AI 평가 결과(조정 반영) 요약이다. 근거에 있는 내용만 쓰고 지어내지 않는다.\n" +
                om.writerWithDefaultPrettyPrinter().writeValueAsString(b) +
                "\n출력 형식: {\"headline\":\"오늘의 한 줄\",\"strengths\":[\"잘한 점\"],\"focus\":[{\"point\":\"개선할 체크 포인트\",\"why\":\"근거(콜 ID와 발화 번호)\",\"say\":\"바로 쓸 수 있는 멘트 예시\"}],\"practice\":\"오늘 연습 과제 한 가지\"}";
        JsonNode r = ai.json("COACH", agentId, p);
        jdbc.update("INSERT INTO tb_daily_coaching (agent_id, coach_dt, basis, content) VALUES (?,?,?::jsonb,?::jsonb) ON CONFLICT (agent_id, coach_dt) DO UPDATE SET basis = EXCLUDED.basis, content = EXCLUDED.content, ack_at = NULL, created_at = now()",
                agentId, dt, om.writeValueAsString(b), om.writeValueAsString(r));
        Hdr.audit(jdbc, user, role, "데일리 코칭 작성", agentId + " " + dt);
        return daily(agentId);
    }

    @PostMapping("/coaching/daily/{agentId}/{dt}/ack")
    public Map<String, Object> ack(@PathVariable String agentId, @PathVariable String dt, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role) {
        jdbc.update("UPDATE tb_daily_coaching SET ack_at = now() WHERE agent_id = ? AND coach_dt = ?::date", agentId, dt);
        Hdr.audit(jdbc, user, role, "데일리 코칭 확인", agentId + " " + dt);
        return daily(agentId);
    }

    /** 코칭 근거: 기준일 전 AI 평가 콜, 체크 포인트별 미이행/부분 빈도와 근거 발화 */
    Map<String, Object> basis(String agentId, LocalDate dt) {
        List<Map<String, Object>> calls = jdbc.queryForList("SELECT c.call_id, c.call_type, c.score, c.risk_nm, e.summary FROM tb_call c JOIN tb_ai_eval e ON e.call_id = c.call_id " +
                "WHERE c.agent_id = ? AND c.call_start_at < ?::date AT TIME ZONE 'Asia/Seoul' ORDER BY c.call_start_at DESC LIMIT 20", agentId, dt.toString());
        List<Map<String, Object>> miss = jdbc.queryForList(
                "SELECT k.check_nm, i.item_nm, COALESCE(d.to_verdict, x.verdict) v, x.call_id, x.evidence::text ev, x.note FROM tb_ai_eval_check x JOIN tb_call c ON c.call_id = x.call_id " +
                "JOIN tb_ai_eval e ON e.call_id = x.call_id JOIN tb_rubric_check k ON k.rubric_id = e.rubric_id AND k.item_id = x.item_id AND k.check_id = x.check_id " +
                "JOIN tb_rubric_item i ON i.rubric_id = e.rubric_id AND i.item_id = x.item_id " +
                "LEFT JOIN tb_qa_adjust d ON d.call_id = x.call_id AND d.item_id = x.item_id AND d.check_id = x.check_id AND d.current_yn " +
                "WHERE c.agent_id = ? AND c.call_start_at < ?::date AT TIME ZONE 'Asia/Seoul' AND COALESCE(d.to_verdict, x.verdict) IN ('N','P') LIMIT 40", agentId, dt.toString());
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("agentId", agentId); b.put("until", dt.minusDays(1).toString()); b.put("calls", calls.size());
        b.put("avgScore", calls.stream().mapToDouble(x -> x.get("score") == null ? 0 : ((Number) x.get("score")).doubleValue()).average().orElse(0));
        b.put("callList", calls); b.put("misses", miss);
        return b;
    }

    // ---------- AI Tutor ----------
    @GetMapping("/tutor/sessions")
    public List<Map<String, Object>> sessions(@RequestParam String agentId) {
        return jdbc.queryForList("SELECT session_id, scenario::text scenario, mode, turns::text turns, score, created_at FROM tb_tutor_session WHERE agent_id = ? ORDER BY created_at DESC LIMIT 20", agentId);
    }

    /** 시나리오 생성: 상품 기준 정보 + 승인된 우수 사례 + (선택) 고객 페르소나 */
    @PostMapping("/tutor/sessions")
    public Map<String, Object> start(@RequestBody Map<String, String> b, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role) throws Exception {
        String agentId = Hdr.req(b.get("agentId"), "상담사를 고르세요."), prod = Hdr.req(b.get("prodCd"), "상품을 고르세요.");
        Map<String, Object> pr = jdbc.queryForMap("SELECT prod_nm, prod_fact FROM tb_product WHERE prod_cd = ?", prod);
        List<Map<String, Object>> cases = jdbc.queryForList("SELECT title, why, tip FROM tb_kdb_case WHERE status = 'APPROVED' AND kind = 'GOOD' LIMIT 5");
        String p = "[용도] AI Tutor 시나리오\nAIG손해보험 TM 상담사 롤플레이용 고객 시나리오를 만든다. 실제 개인정보는 넣지 않는다.\n상품: " + pr.get("prod_nm") + "\n상품 기준: " + pr.get("prod_fact") +
                "\n난이도/페르소나 요청: " + Objects.toString(b.get("persona"), "자동") + "\n참고 우수 사례: " + om.writeValueAsString(cases) +
                "\n출력 형식: {\"title\":\"\",\"customer\":{\"age\":0,\"sex\":\"\",\"persona\":\"\",\"concern\":\"\",\"objection\":\"\"},\"goal\":\"상담사 목표\",\"must\":[\"꼭 안내할 것\"],\"opening\":\"고객 첫 마디\"}";
        JsonNode sc = ai.json("TUTOR", agentId, p);
        String id = "T-" + UUID.randomUUID().toString().substring(0, 8);
        ArrayNode turns = om.createArrayNode();
        turns.addObject().put("who", "CUST").put("text", sc.path("opening").asText("여보세요?"));
        jdbc.update("INSERT INTO tb_tutor_session (session_id, agent_id, scenario, mode, turns) VALUES (?,?,?::jsonb,?,?::jsonb)", id, agentId, om.writeValueAsString(sc), Objects.toString(b.get("mode"), "TEXT"), om.writeValueAsString(turns));
        Hdr.audit(jdbc, user, role, "AI Tutor 시작", id);
        return session(id);
    }

    @GetMapping("/tutor/sessions/{id}")
    public Map<String, Object> session(@PathVariable String id) {
        List<Map<String, Object>> r = jdbc.queryForList("SELECT session_id, agent_id, scenario::text scenario, mode, turns::text turns, score, created_at FROM tb_tutor_session WHERE session_id = ?", id);
        if (r.isEmpty()) throw new IngestException(404, "세션이 없습니다.");
        return r.get(0);
    }

    /** 상담사 발화 → AI 고객 응답 */
    @PostMapping("/tutor/sessions/{id}/turn")
    public Map<String, Object> turn(@PathVariable String id, @RequestBody Map<String, String> b) throws Exception {
        Map<String, Object> s = session(id);
        if (s.get("score") != null) throw new IngestException(409, "이미 끝난 세션입니다.");
        ArrayNode turns = (ArrayNode) om.readTree((String) s.get("turns"));
        turns.addObject().put("who", "AGENT").put("text", Hdr.req(b.get("text"), "말할 내용을 입력하세요."));
        String p = "[용도] AI Tutor 고객 응답\n너는 아래 시나리오의 고객이다. 고객 입장에서 짧게(1~2문장) 자연스러운 구어체로 답한다. 상담사가 잘 설명하면 조금씩 마음을 연다.\n시나리오: " + s.get("scenario") +
                "\n지금까지 대화: " + om.writeValueAsString(turns) + "\n출력 형식: {\"reply\":\"고객 말\",\"mood\":\"긍정|보통|부정\",\"hint\":\"상담사에게 줄 짧은 힌트(화면 표시용)\",\"end\":false}";
        JsonNode r = ai.json("TUTOR", (String) s.get("agent_id"), p);
        ObjectNode t = turns.addObject().put("who", "CUST").put("text", r.path("reply").asText("..."));
        t.put("mood", r.path("mood").asText("")); t.put("hint", r.path("hint").asText(""));
        jdbc.update("UPDATE tb_tutor_session SET turns = ?::jsonb WHERE session_id = ?", om.writeValueAsString(turns), id);
        Map<String, Object> o = new LinkedHashMap<>(session(id)); o.put("end", r.path("end").asBoolean(false));
        return o;
    }

    /** 롤플레이 평가 */
    @PostMapping("/tutor/sessions/{id}/finish")
    public Map<String, Object> finish(@PathVariable String id) throws Exception {
        Map<String, Object> s = session(id);
        String p = "[용도] AI Tutor 평가\n아래 롤플레이에서 상담사의 응대를 평가한다. 시나리오의 must 항목 안내 여부를 확인하고 대화에 있는 근거로만 판단한다.\n시나리오: " + s.get("scenario") + "\n대화: " + s.get("turns") +
                "\n출력 형식: {\"score\":0,\"good\":[\"잘한 점\"],\"improve\":[\"개선할 점\"],\"must\":[{\"item\":\"\",\"done\":true}],\"tip\":\"다음 연습 팁\"}";
        JsonNode r = ai.json("TUTOR", (String) s.get("agent_id"), p);
        ObjectNode sc = (ObjectNode) om.readTree((String) s.get("scenario")); sc.set("result", r);
        jdbc.update("UPDATE tb_tutor_session SET score = ?, scenario = ?::jsonb WHERE session_id = ?", Math.max(0, Math.min(100, r.path("score").asInt(0))), om.writeValueAsString(sc), id);
        return session(id);
    }
}
