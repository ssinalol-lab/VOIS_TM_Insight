package com.powervoice.vois.pipeline;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * AI QA: 평가 기준(tb_rubric_*) + 마스킹된 전사 → LLM → 체크 포인트별 Y/P/N/NA 판정.
 * 점수는 판정으로 계산한다 (Y=1, P=0.5, N=0, NA=1 × 배점). AI 원판정은 tb_ai_eval_check 에 보존,
 * 사람 조정(tb_qa_adjust current_yn)을 반영한 점수를 tb_call.score 에 캐시한다.
 */
@Service
public class QaService {
    private static final Map<String, Double> W = Map.of("Y", 1.0, "P", 0.5, "N", 0.0, "NA", 1.0);
    private final JdbcTemplate jdbc;
    private final ObjectMapper om;
    private final LlmConfig.LlmRouter llm;
    private final boolean split;
    public QaService(JdbcTemplate jdbc, ObjectMapper om, LlmConfig.LlmRouter llm, PipelineProperties props) {
        this.jdbc = jdbc; this.om = om; this.llm = llm;
        this.split = props.llm() != null && "item".equalsIgnoreCase(props.llm().qaSplit());
    }

    /**
     * LLM 판정 JSON. split=false: 한 번에 / true: 평가 항목별로 나눠 호출 후 합치고, 요약/고객 정보는 따로 한 번.
     * 작은 자체 LLM(Gemma 등)에서 한 번에 체크 포인트 수십 개를 판정하면 흔들리므로 분할을 쓴다.
     */
    public JsonNode infer(LlmClient c, String callId, boolean split) throws Exception {
        long t0 = System.currentTimeMillis();
        try {
            JsonNode L;
            if (!split) L = parseJson(c.complete(callId, prompt(callId)));
            else {
                String rid = rubricIdFor(jdbc.queryForObject("SELECT call_type FROM tb_call WHERE call_id = ?", String.class, callId));
                ObjectNode o = (ObjectNode) parseJson(c.complete(callId, prompt(callId, "", true)));
                var items = o.putArray("items");
                for (Item i : rubric(rid)) {
                    JsonNode r = parseJson(c.complete(callId, prompt(callId, i.id(), false)));
                    JsonNode it = find(r.path("items"), i.id());
                    if (it.isMissingNode() && r.path("items").size() == 1) it = r.path("items").get(0);
                    if (!it.isMissingNode()) items.add(it);
                }
                o.put("split", true);
                L = o;
            }
            apiLog(c, callId, System.currentTimeMillis() - t0, 200, null);
            return L;
        } catch (Exception e) { apiLog(c, callId, System.currentTimeMillis() - t0, 500, e.getMessage()); throw e; }
    }

    public boolean available() { return llm.client() != null; }

    public record Check(String id, String nm, double pts) {}
    public record Item(String id, String nm, String basis, boolean crit, List<Check> checks) {}
    /** 표준 스크립트 구간 (구간명, 안내 내용, 표준 문구) */
    public record Sec(String t, String d, String x) {}
    /** 미리 재평가용: 게시 전 초안 기준(이름, 항목, 상품별 스크립트)으로 프롬프트를 만든다 */
    public record Override(String name, List<Item> items, String scriptNm, String scriptVer, List<Sec> script) {}

    public List<Item> rubric(String rubricId) {
        Map<String, Item> m = new LinkedHashMap<>();
        jdbc.query("SELECT item_id, item_nm, basis, critical_yn FROM tb_rubric_item WHERE rubric_id = ? ORDER BY seq", rs -> {
            m.put(rs.getString(1), new Item(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBoolean(4), new ArrayList<>()));
        }, rubricId);
        jdbc.query("SELECT item_id, check_id, check_nm, pts FROM tb_rubric_check WHERE rubric_id = ? ORDER BY item_id, seq", rs -> {
            m.get(rs.getString(1)).checks().add(new Check(rs.getString(2), rs.getString(3), rs.getDouble(4)));
        }, rubricId);
        return new ArrayList<>(m.values());
    }

    public String rubricIdFor(String callType) {
        return jdbc.queryForObject("SELECT rubric_id FROM tb_rubric WHERE call_type = ? AND status = 'ACTIVE' ORDER BY valid_from DESC NULLS LAST LIMIT 1", String.class,
                "NONSUB".equals(callType) ? "NONSUB" : "SUB");
    }

    public String prompt(String callId) { return prompt(callId, null, true); }

    /**
     * onlyItem: null = 모든 항목, "" = 항목 없음(요약/고객 정보만), 그 외 = 해당 항목만 (항목별 분할 호출, 작은 자체 LLM용).
     * meta: 요약/고객 프로필/답변/전망 출력 포함 여부
     */
    public String prompt(String callId, String onlyItem, boolean meta) { return prompt(callId, onlyItem, meta, null); }

    /** 게시된 표준 스크립트 (청약 콜만, 상품별) */
    Override activeScript(String prod) {
        List<Map<String, Object>> s = jdbc.queryForList("SELECT script_id, script_nm, version FROM tb_script WHERE prod_cd = ? ORDER BY valid_from DESC NULLS LAST LIMIT 1", prod);
        if (s.isEmpty()) return null;
        List<Sec> sec = jdbc.query("SELECT section_nm, topic, std_text FROM tb_script_section WHERE script_id = ? ORDER BY seq", (rs, i) -> new Sec(rs.getString(1), rs.getString(2), rs.getString(3)), s.get(0).get("script_id"));
        return new Override(null, null, (String) s.get(0).get("script_nm"), (String) s.get(0).get("version"), sec);
    }

    static String scriptRef(Override s) {
        if (s == null || s.script() == null || s.script().isEmpty()) return "";
        StringBuilder b = new StringBuilder("[표준 스크립트] ").append(s.scriptNm()).append(" (").append(s.scriptVer()).append(") - 상담사가 이 문구와 같은 뜻으로 안내했는지 참고하세요. 글자가 달라도 뜻이 같으면 충족입니다.\n");
        for (Sec x : s.script()) b.append("- ").append(x.t()).append(" (").append(x.d()).append("): ").append(x.x()).append('\n');
        return b.append('\n').toString();
    }

    public String prompt(String callId, String onlyItem, boolean meta, Override ov) {
        Map<String, Object> c = jdbc.queryForMap("SELECT c.call_type, c.cust_age, c.rec_layout, c.prod_cd, p.prod_nm, p.prod_fact FROM tb_call c LEFT JOIN tb_product p ON p.prod_cd = c.prod_cd WHERE c.call_id = ?", callId);
        String rid = ov == null ? rubricIdFor((String) c.get("call_type")) : null;
        String rnm = ov == null ? jdbc.queryForObject("SELECT rubric_nm FROM tb_rubric WHERE rubric_id = ?", String.class, rid) : ov.name();
        List<Map<String, Object>> u = jdbc.queryForList("SELECT seq, speaker, start_ms, text_masked, syl_rate FROM tb_utterance WHERE call_id = ? ORDER BY seq", callId);
        double avg = u.stream().filter(x -> "AGENT".equals(x.get("speaker")) && x.get("syl_rate") != null).mapToDouble(x -> ((Number) x.get("syl_rate")).doubleValue()).average().orElse(0);
        Integer age = c.get("cust_age") == null ? null : ((Number) c.get("cust_age")).intValue();
        StringBuilder sb = new StringBuilder();
        sb.append("당신은 AIG손해보험 TM(전화 모집) 녹취의 완전판매/품질(QA) 평가자입니다. 아래 [평가 기준]의 체크 포인트마다 통화 전사를 근거로 판정하세요. 근거가 없는 내용은 추측하지 말고 N으로 판정합니다.\n\n");
        sb.append("[통화 정보]\n- 상품: ").append(Objects.toString(c.get("prod_nm"), "미상"))
          .append("\n- 통화 유형: ").append("NONSUB".equals(c.get("call_type")) ? "미청약" : "청약")
          .append("\n- 고객 나이: ").append(age == null ? "미상" : age + "세").append(age != null && age >= 65 ? " (만 65세 이상 고령자)" : "")
          .append("\n- 녹취: ").append(Objects.toString(c.get("rec_layout"), "-"))
          .append("\n- 상담사 평균 발화 속도: ").append(avg > 0 ? String.format("%.2f", avg) : "측정 불가").append(" 음절/초 (녹취에서 측정)\n\n");
        sb.append("[상품 기준 정보] (AIG 홈페이지 공시 기준)\n").append(Objects.toString(c.get("prod_fact"), "-"))
          .append("\n공통: 전화 청약은 증권 받은 날부터 15일, 청약일부터 30일 이내 철회 가능. 만 65세 이상 고객은 청약일부터 45일 이내 철회 가능. 개인(신용)정보 동의는 수집/이용, 조회, 제공, 민감정보 처리 4개 항목. 마케팅 활용 동의는 선택.\n\n");
        if (!"NONSUB".equals(c.get("call_type")) && c.get("prod_cd") != null)
            sb.append(scriptRef(ov == null ? activeScript((String) c.get("prod_cd")) : ov));
        List<Item> R = new ArrayList<>(ov == null ? rubric(rid) : ov.items());
        if (onlyItem != null) R.removeIf(i -> !i.id().equals(onlyItem));
        if (!R.isEmpty()) sb.append("[평가 기준] ").append(rnm).append('\n');
        for (Item i : R) {
            sb.append("- 항목 ").append(i.id()).append(" | ").append(i.nm()).append(" | 근거: ").append(i.basis()).append(i.crit() ? " | 중대 항목" : "").append('\n');
            for (Check k : i.checks()) sb.append("  - ").append(k.id()).append(": ").append(k.nm()).append(" (").append(fmt(k.pts())).append("점)\n");
        }
        sb.append("""

[판정 규칙]
- v는 Y(충족), P(일부 충족), N(미충족), NA(이 통화에 해당 없음) 중 하나. 예: 상해보험의 면책기간, 65세 미만 고객의 45일 안내, 청약하지 않은 통화의 청약 단계는 NA.
- 같은 뜻이면 다른 표현도 인정한다. 고객 질문에 사실과 다르게 답했다면 관련 체크 포인트는 N.
- 속도 체크 포인트는 전사의 [음절/초] 값과 상담사 평균을 비교한다.
- ev에는 근거가 된 발화 번호(전사 맨 앞 숫자)를 적는다. 충족이면 이행한 발화, 미충족이면 빠지거나 잘못된 발화 위치.
- note는 판정 이유를 한국어 한 문장으로, 사람이 바로 확인할 수 있게 구체적으로 쓴다.
- conf는 그 항목 판정에 대한 확신(0~100). STT 오인식이나 화자 혼동이 의심되면 낮춘다.

[통화 전사] 개인정보는 ●로 가렸습니다
""");
        for (Map<String, Object> x : u) {
            int ms = x.get("start_ms") == null ? 0 : ((Number) x.get("start_ms")).intValue();
            sb.append(x.get("seq")).append(' ').append("AGENT".equals(x.get("speaker")) ? "상담사" : "고객").append(' ')
              .append(String.format("%02d:%02d", ms / 60000, (ms / 1000) % 60));
            if ("AGENT".equals(x.get("speaker")) && x.get("syl_rate") != null) sb.append(" [").append(x.get("syl_rate")).append("음절/초]");
            sb.append(": ").append(x.get("text_masked")).append('\n');
        }
        sb.append("\n[출력] 다른 글 없이 JSON 하나만:\n{");
        if (!R.isEmpty()) sb.append("\"items\":[");
        for (int a = 0; a < R.size(); a++) {
            Item i = R.get(a); if (a > 0) sb.append(',');
            sb.append("{\"id\":\"").append(i.id()).append("\",\"checks\":[");
            for (int b = 0; b < i.checks().size(); b++) { if (b > 0) sb.append(','); sb.append("{\"id\":\"").append(i.checks().get(b).id()).append("\",\"v\":\"Y|P|N|NA 중 하나\",\"ev\":[],\"note\":\"\"}"); }
            sb.append("],\"conf\":0}");
        }
        if (!R.isEmpty()) sb.append("]");
        if (!meta) return sb.append("}\n").toString();
        if (!R.isEmpty()) sb.append(',');
        sb.append("\"pii\":[],\"summary\":\"통화 요약 2문장\",\"outcome\":\"청약|미청약|보류\",\"reason\":\"청약 또는 미청약 결정 요인 한 문장\",\"risks\":[\"위험 이슈\"],\"coach\":[\"상담사 코칭 포인트\"],\"conf\":0,")
          .append("\"cust\":{\"persona\":\"고객 한 줄 묘사 (나이대, 상황, 성향. 이름 등 개인정보 제외)\",\"interest\":[\"관심사\"],\"pain\":[\"페인포인트/걱정\"],\"objection\":[\"거절 사유/우려\"],\"drop\":{\"i\":-1,\"why\":\"\"}},")
          .append("\"ans\":{\"prod\":\"고객이 청약하기로 한 상품명 (없으면 미확인)\",\"prem\":\"월 보험료 숫자(원) 또는 미확인\",\"disc\":\"모두 아니오|예 있음|미확인\",\"pi\":\"동의|거부|미확인\",\"mk\":\"동의|거부|미확인\",\"ev\":{\"prod\":[],\"prem\":[],\"disc\":[],\"pi\":[],\"mk\":[]}},")
          .append("\"fut\":{\"kind\":\"청약 콜이면 유지, 미청약 콜이면 계약\",\"lv\":\"high|mid|low\",\"why\":\"근거 한 문장\"}}\n")
          .append("ans는 고객이 실제로 말한 답만 적고 ev에 그 발화 번호를 넣는다. 말하지 않았으면 미확인.\npii에는 전사에 남아 있는 사람 이름, 주소, 계좌 같은 개인정보 원문을 넣는다(없으면 빈 배열).");
        return sb.toString();
    }

    /** 미리 재평가: 초안 기준으로 실제 LLM 판정 → 점수 계산만 하고 저장하지 않는다 */
    public double previewScore(String callId, Override ov) throws Exception {
        if (llm.client() == null) throw new HoldException("LLM 엔진이 설정되지 않았습니다");
        JsonNode L = parseJson(llm.client().complete(callId, prompt(callId, null, false, ov)));
        if (!L.path("items").isArray()) throw new IllegalStateException("AI 응답 형식 오류 (items 없음)");
        double total = 0;
        for (Item i : ov.items()) {
            JsonNode y = find(L.path("items"), i.id());
            for (Check k : i.checks()) { String v = find(y.path("checks"), k.id()).path("v").asText("N"); total += k.pts() * W.getOrDefault(v, 0.0); }
        }
        return Math.round(total * 10) / 10.0;
    }

    /** LLM 호출 → 검증 → 저장. 반환: 조정 반영 점수 */
    @Transactional
    public double evaluate(String callId) throws Exception {
        if (llm.client() == null) throw new HoldException("LLM 엔진이 설정되지 않았습니다 (vois.llm.engine=claude|sllm)");
        JsonNode L = infer(llm.client(), callId, split);
        if (!L.path("items").isArray()) throw new IllegalStateException("AI 응답 형식 오류 (items 없음)");
        String rid = rubricIdFor(jdbc.queryForObject("SELECT call_type FROM tb_call WHERE call_id = ?", String.class, callId));
        int nU = jdbc.queryForObject("SELECT COUNT(*) FROM tb_utterance WHERE call_id = ?", Integer.class, callId);
        List<Item> R = rubric(rid);

        jdbc.update("DELETE FROM tb_ai_eval WHERE call_id = ?", callId); // 재평가: 이전 AI 원판정 교체 (조정 이력은 유지)
        double total = 0; int minConf = 100;
        List<Object[]> rows = new ArrayList<>();
        for (Item i : R) {
            JsonNode y = find(L.path("items"), i.id());
            int conf = clamp(y.path("conf").asInt(50)); minConf = Math.min(minConf, conf);
            for (Check k : i.checks()) {
                JsonNode q = find(y.path("checks"), k.id());
                String v = q.path("v").asText("N"); if (!W.containsKey(v)) v = "N";
                List<Integer> ev = new ArrayList<>();
                for (JsonNode e : q.path("ev")) { int j = e.asInt(-1); if (j >= 0 && j < nU && ev.size() < 6) ev.add(j); }
                double got = k.pts() * W.get(v); total += got;
                rows.add(new Object[]{callId, i.id(), k.id(), v, got, ev.toArray(new Integer[0]), trim(q.path("note").asText(""), 240), conf});
            }
        }
        ObjectNode fut = L.path("fut").isObject() ? (ObjectNode) L.path("fut") : om.createObjectNode();
        jdbc.update("INSERT INTO tb_ai_eval (call_id, rubric_id, engine, model, ai_total, conf, summary, outcome, reason, speech_rate, fut_kind, fut_level, fut_why, pii, raw) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?::jsonb,?::jsonb)",
                callId, rid, llm.client().engine(), llm.client().model(), Math.round(total * 10) / 10.0, clamp(L.path("conf").asInt(minConf)),
                trim(L.path("summary").asText(""), 400), trim(L.path("outcome").asText(""), 20), trim(L.path("reason").asText(""), 300),
                jdbc.queryForObject("SELECT ROUND(AVG(syl_rate),2) FROM tb_utterance WHERE call_id = ? AND speaker='AGENT' AND syl_rate IS NOT NULL", Double.class, callId),
                trim(fut.path("kind").asText(null), 10), List.of("high", "mid", "low").contains(fut.path("lv").asText()) ? fut.path("lv").asText() : null, fut.path("why").asText(null),
                om.writeValueAsString(L.path("pii")), om.writeValueAsString(L));
        for (Object[] r : rows)
            jdbc.update(con -> {
                var ps = con.prepareStatement("INSERT INTO tb_ai_eval_check (call_id, item_id, check_id, verdict, got_pts, evidence, note, item_conf) VALUES (?,?,?,?,?,?,?,?)");
                ps.setString(1, (String) r[0]); ps.setString(2, (String) r[1]); ps.setString(3, (String) r[2]); ps.setString(4, (String) r[3]);
                ps.setDouble(5, (Double) r[4]); ps.setArray(6, con.createArrayOf("integer", (Integer[]) r[5])); ps.setString(7, (String) r[6]); ps.setInt(8, (Integer) r[7]);
                return ps;
            });
        JsonNode cu = L.path("cust");
        if (cu.isObject()) {
            jdbc.update(con -> {
                var ps = con.prepareStatement("INSERT INTO tb_cust_profile (call_id, persona, interest, pain, objection, drop_seq, answers) VALUES (?,?,?,?,?,?,?::jsonb) " +
                        "ON CONFLICT (call_id) DO UPDATE SET persona=EXCLUDED.persona, interest=EXCLUDED.interest, pain=EXCLUDED.pain, objection=EXCLUDED.objection, drop_seq=EXCLUDED.drop_seq, answers=EXCLUDED.answers");
                ps.setString(1, callId); ps.setString(2, cu.path("persona").asText(""));
                ps.setArray(3, con.createArrayOf("text", strs(cu.path("interest")))); ps.setArray(4, con.createArrayOf("text", strs(cu.path("pain")))); ps.setArray(5, con.createArrayOf("text", strs(cu.path("objection"))));
                int d = cu.path("drop").path("i").asInt(-1); if (d >= 0) ps.setInt(6, d); else ps.setNull(6, java.sql.Types.INTEGER);
                try { ps.setString(7, om.writeValueAsString(L.path("ans"))); } catch (Exception e) { ps.setString(7, "{}"); }
                return ps;
            });
        }
        return rescore(callId);
    }

    /** 사람 조정 (평가자 조정 / 재평가 반영 공통). 원판정은 보존하고 현재 조정만 바꾼 뒤 점수 재계산 */
    @Transactional
    public double adjust(String callId, String item, String chk, String to, String reason, String src, String appealId, String user) {
        List<String> ai = jdbc.queryForList("SELECT verdict FROM tb_ai_eval_check WHERE call_id = ? AND item_id = ? AND check_id = ?", String.class, callId, item, chk);
        if (ai.isEmpty()) throw new IllegalArgumentException("AI 평가 결과가 없습니다.");
        String from = jdbc.queryForList("SELECT to_verdict FROM tb_qa_adjust WHERE call_id = ? AND item_id = ? AND check_id = ? AND current_yn ORDER BY adjusted_at DESC LIMIT 1", String.class, callId, item, chk).stream().findFirst().orElse(ai.get(0));
        jdbc.update("UPDATE tb_qa_adjust SET current_yn = false WHERE call_id = ? AND item_id = ? AND check_id = ? AND current_yn", callId, item, chk);
        jdbc.update("INSERT INTO tb_qa_adjust (call_id, item_id, check_id, from_verdict, to_verdict, reason, src, appeal_id, adjusted_by, current_yn) VALUES (?,?,?,?,?,?,?,?,?, true)",
                callId, item, chk, from, to, reason, src, appealId, user);
        return rescore(callId);
    }

    /** AI 원판정 + 현재 유효한 사람 조정 → 점수/대표 위험 항목을 tb_call 에 반영 */
    public double rescore(String callId) {
        String rid = jdbc.queryForObject("SELECT rubric_id FROM tb_ai_eval WHERE call_id = ?", String.class, callId);
        Map<String, String> adj = new HashMap<>();
        jdbc.query("SELECT item_id, check_id, to_verdict FROM tb_qa_adjust WHERE call_id = ? AND current_yn ORDER BY adjusted_at", rs -> { adj.put(rs.getString(1) + ":" + rs.getString(2), rs.getString(3)); }, callId);
        Map<String, String> ai = new HashMap<>();
        jdbc.query("SELECT item_id, check_id, verdict FROM tb_ai_eval_check WHERE call_id = ?", rs -> { ai.put(rs.getString(1) + ":" + rs.getString(2), rs.getString(3)); }, callId);
        double total = 0; String risk = null;
        for (Item i : rubric(rid)) {
            double sc = 0, max = 0;
            for (Check k : i.checks()) { String v = adj.getOrDefault(i.id() + ":" + k.id(), ai.getOrDefault(i.id() + ":" + k.id(), "N")); sc += k.pts() * W.getOrDefault(v, 0.0); max += k.pts(); }
            total += sc;
            if (risk == null && i.crit() && sc < max) risk = i.nm().replaceFirst("^VRS \\d구간 / ", "");
        }
        double score = Math.round(total * 10) / 10.0;
        jdbc.update("UPDATE tb_call SET score = ?, risk_nm = ?, status = CASE WHEN status IN ('CONFIRMED') THEN status ELSE 'REVIEW' END, updated_at = now() WHERE call_id = ?", score, risk, callId);
        return score;
    }

    JsonNode parseJson(String t) throws Exception {
        int a = t.indexOf('{'), b = t.lastIndexOf('}');
        if (a < 0 || b <= a) throw new IllegalStateException("AI 응답에서 JSON을 찾지 못했습니다");
        return om.readTree(t.substring(a, b + 1));
    }
    static JsonNode find(JsonNode arr, String id) {
        for (JsonNode n : arr) if (id.equals(n.path("id").asText())) return n;
        return com.fasterxml.jackson.databind.node.MissingNode.getInstance();
    }
    private static String[] strs(JsonNode a) { List<String> o = new ArrayList<>(); for (JsonNode n : a) o.add(n.asText()); return o.toArray(new String[0]); }
    private static int clamp(int v) { return Math.max(5, Math.min(99, v)); }
    private static String trim(String s, int n) { return s == null ? null : s.length() > n ? s.substring(0, n) : s; }
    private static String fmt(double v) { return v == Math.floor(v) ? String.valueOf((long) v) : String.valueOf(v); }
    private void apiLog(LlmClient c, String callId, long ms, int code, String err) {
        jdbc.update("INSERT INTO tb_api_call_log (target, endpoint, call_id, status_code, elapsed_ms, err_msg) VALUES ('LLM',?,?,?,?,?)",
                "QA " + c.engine() + " " + c.model(), callId, code, (int) ms, err == null ? null : trim(err, 500));
    }
}
