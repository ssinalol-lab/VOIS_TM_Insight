package com.powervoice.vois.cov;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.powervoice.vois.ai.AiService;
import com.powervoice.vois.ingest.IngestException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Supplier;

/**
 * 보장분석: 조회 동의 → 마이데이터 조회(게이트웨이) → 표준 담보 코드로 정리 → 연령대별 권장 기준 대비 공백(규칙) → AI 설명/상품 제안(해지 권유 금지)
 * → 고객 셀프 URL(7일, 열람 이력), 90일 내 만기/갱신 알림. 권장 기준은 tb_setting cov.std (없으면 기본 예시 값).
 */
@RestController
@RequestMapping("/api/v1/coverage")
public class CoverageController {
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private final JdbcTemplate jdbc;
    private final MydataGateway gw;
    private final MockMydataGateway mock;
    private final AiService ai;
    private final ObjectMapper om;
    public CoverageController(JdbcTemplate jdbc, MydataGateway gw, MockMydataGateway mock, AiService ai, ObjectMapper om) { this.jdbc = jdbc; this.gw = gw; this.mock = mock; this.ai = ai; this.om = om; }

    @GetMapping("/customers")
    public List<Map<String, Object>> customers() {
        return jdbc.queryForList("SELECT c.*, (SELECT MAX(expire_at) FROM tb_cov_consent s WHERE s.cust_id = c.cust_id AND s.expire_at > now()) consent_until, " +
                "(SELECT MAX(created_at) FROM tb_cov_snapshot s WHERE s.cust_id = c.cust_id) last_fetch FROM tb_customer c ORDER BY cust_id");
    }

    @GetMapping("/{custId}")
    public Map<String, Object> get(@PathVariable String custId) {
        Map<String, Object> o = new LinkedHashMap<>(jdbc.queryForMap("SELECT * FROM tb_customer WHERE cust_id = ?", custId));
        o.put("consent", jdbc.queryForList("SELECT scope, agreed_at, expire_at FROM tb_cov_consent WHERE cust_id = ? AND expire_at > now() ORDER BY agreed_at DESC LIMIT 1", custId).stream().findFirst().orElse(null));
        o.put("snapshot", jdbc.queryForList("SELECT snap_id, contracts::text contracts, gaps::text gaps, ai_result::text ai_result, created_at FROM tb_cov_snapshot WHERE cust_id = ? ORDER BY snap_id DESC LIMIT 1", custId).stream().findFirst().orElse(null));
        o.put("links", jdbc.queryForList("SELECT link_id, expire_at, views::text views, created_at FROM tb_cov_link WHERE cust_id = ? ORDER BY created_at DESC", custId));
        o.put("apiLog", jdbc.queryForList("SELECT endpoint, status_code, elapsed_ms, created_at FROM tb_api_call_log WHERE target = 'MYDATA' AND req_summary->>'cust' = ? ORDER BY log_id DESC LIMIT 20", custId));
        o.put("std", std(((Number) o.get("age")).intValue()));
        o.put("gateway", gw.name());
        return o;
    }

    /** 고객 조회 동의 (전송요구, 90일) */
    @PostMapping("/{custId}/consent")
    public Map<String, Object> consent(@PathVariable String custId, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role) {
        jdbc.update("INSERT INTO tb_cov_consent (cust_id, scope, expire_at) VALUES (?, 'insurance.list insurance.basic insurance.contract', now() + interval '90 days')", custId);
        audit(user, role, "보장분석 조회 동의", custId);
        return get(custId);
    }

    /** 마이데이터 조회 → 정리 → 공백 계산 → 스냅샷 저장 */
    @PostMapping("/{custId}/fetch")
    public Map<String, Object> fetch(@PathVariable String custId, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role) throws Exception {
        if (jdbc.queryForObject("SELECT COUNT(*) FROM tb_cov_consent WHERE cust_id = ? AND expire_at > now()", Integer.class, custId) == 0) throw new IngestException(409, "고객 조회 동의가 없습니다.");
        call(custId, "/oauth/2.0/token", () -> gw.token(custId));
        JsonNode ls = call(custId, "/v1/insurance/insurances", () -> gw.insurances(custId));
        ArrayNode pol = om.createArrayNode();
        for (JsonNode it : ls.path("insu_list")) {
            String n = it.path("insu_num").asText();
            JsonNode bs = call(custId, "/v1/insurance/insurances/basic", () -> gw.basic(custId, n));
            JsonNode ct = call(custId, "/v1/insurance/insurances/contracts", () -> gw.contracts(custId, n));
            ObjectNode p = pol.addObject().put("no", n).put("insurer", bs.path("insurer_name").asText()).put("prod", it.path("prod_name").asText()).put("type", it.path("insu_type").asText())
                    .put("start", ymd(bs.path("issue_date").asText())).put("end", ymd(bs.path("exp_date").asText())).put("renew", bs.path("is_renewable").asBoolean()).put("pay", bs.path("pay_amt").asLong());
            ArrayNode cov = p.putArray("cov");
            for (JsonNode x : ct.path("contract_list")) cov.addObject().put("code", x.path("std_code").asText()).put("name", x.path("contract_name").asText()).put("amt", x.path("contract_face_amt").asLong());
        }
        int age = jdbc.queryForObject("SELECT age FROM tb_customer WHERE cust_id = ?", Integer.class, custId);
        ArrayNode gaps = gaps(pol, std(age));
        jdbc.update("INSERT INTO tb_cov_snapshot (cust_id, contracts, gaps) VALUES (?,?::jsonb,?::jsonb)", custId, om.writeValueAsString(pol), om.writeValueAsString(gaps));
        audit(user, role, "보장분석 조회", custId + " 가입 보험 " + pol.size() + "건");
        return get(custId);
    }

    /** AI 설명 + AIG 상품 제안 (해지 권유 금지, 보험료는 청약시스템 계산 또는 공시 예시만) */
    @PostMapping("/{custId}/ai")
    public Map<String, Object> explain(@PathVariable String custId, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role) throws Exception {
        Map<String, Object> s = jdbc.queryForList("SELECT snap_id, contracts::text contracts, gaps::text gaps FROM tb_cov_snapshot WHERE cust_id = ? ORDER BY snap_id DESC LIMIT 1", custId).stream().findFirst().orElseThrow(() -> new IngestException(409, "먼저 조회하세요."));
        Map<String, Object> c = jdbc.queryForMap("SELECT cust_label, age FROM tb_customer WHERE cust_id = ?", custId);
        ArrayNode prods = om.createArrayNode();
        for (String p : jdbc.queryForList("SELECT prod_cd FROM tb_product WHERE use_yn ORDER BY prod_cd", String.class)) {
            ObjectNode x = (ObjectNode) call(custId, "/aig/v1/products/" + p + "/coverages", () -> gw.aigCoverages(p));
            x.set("quote", call(custId, "/aig/v1/quotes", () -> gw.quote(custId, p)));
            prods.add(x);
        }
        String prompt = "[용도] 보장분석 설명\n너는 AIG손해보험 TM 상담사를 돕는 보장분석 도우미다. 고객: " + c.get("cust_label") + "\n가입 보험(마이데이터): " + s.get("contracts") + "\n보장 공백 계산(규칙): " + s.get("gaps") +
                "\nAIG 상품 담보와 보험료: " + om.writeValueAsString(prods) +
                "\n규칙: 기존 보험 해지/전환을 권유하지 않는다. 보험료는 quote에 있는 값만 쓰고 없으면 '청약시스템 계산'이라고 쓴다. 공백은 계산 결과만 근거로 한다.\n" +
                "출력 형식: {\"explain\":\"고객에게 할 설명 3문장\",\"proposals\":[{\"prod_cd\":\"\",\"why\":\"어떤 공백을 채우는지\",\"premium\":\"\"}],\"compare\":\"기존 보험과 겹치는 보장 안내\",\"caution\":\"안내 시 유의 사항\"}";
        JsonNode r = ai.json("COVERAGE", custId, prompt);
        jdbc.update("UPDATE tb_cov_snapshot SET ai_result = ?::jsonb WHERE snap_id = ?", om.writeValueAsString(r), s.get("snap_id"));
        audit(user, role, "보장분석 AI 설명", custId);
        return get(custId);
    }

    /** 고객 셀프 URL (유효 7일) */
    @PostMapping("/{custId}/link")
    public Map<String, Object> link(@PathVariable String custId, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role) {
        String id = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        jdbc.update("INSERT INTO tb_cov_link (link_id, cust_id, expire_at, views) VALUES (?,?, now() + interval '7 days', '[]'::jsonb)", id, custId);
        audit(user, role, "셀프 보장분석 URL 발송", custId);
        return get(custId);
    }

    /** 고객 셀프 화면 (링크로 열람, 열람 이력 기록) */
    @GetMapping("/self/{linkId}")
    public Map<String, Object> self(@PathVariable String linkId) {
        List<Map<String, Object>> l = jdbc.queryForList("SELECT cust_id FROM tb_cov_link WHERE link_id = ? AND expire_at > now()", linkId);
        if (l.isEmpty()) throw new IngestException(410, "만료되었거나 없는 링크입니다.");
        String c = (String) l.get(0).get("cust_id");
        jdbc.update("UPDATE tb_cov_link SET views = views || jsonb_build_array(now()) WHERE link_id = ?", linkId);
        Map<String, Object> g = get(c);
        Map<String, Object> o = new LinkedHashMap<>(); o.put("cust_label", g.get("cust_label")); o.put("snapshot", g.get("snapshot"));
        return o;
    }

    /** 90일 내 만기/갱신 알림 */
    @GetMapping("/renewals")
    public List<Map<String, Object>> renewals() throws Exception {
        List<Map<String, Object>> out = new ArrayList<>();
        LocalDate today = LocalDate.now(KST);
        for (Map<String, Object> s : jdbc.queryForList("SELECT DISTINCT ON (cust_id) cust_id, contracts::text contracts FROM tb_cov_snapshot ORDER BY cust_id, snap_id DESC")) {
            for (JsonNode p : om.readTree((String) s.get("contracts"))) {
                long d = ChronoUnit.DAYS.between(today, LocalDate.parse(p.path("end").asText()));
                if (d >= 0 && d <= 90) out.add(Map.of("cust_id", s.get("cust_id"), "prod", p.path("prod").asText(), "end", p.path("end").asText(), "days", d, "kind", p.path("renew").asBoolean() ? "갱신" : "만기"));
            }
        }
        out.sort(Comparator.comparingLong(m -> (Long) m.get("days")));
        return out;
    }

    @GetMapping("/endpoints")
    public List<Map<String, String>> endpoints() {
        return List.of(Map.of("m", "POST", "path", "/oauth/2.0/token", "nm", "마이데이터 인가 (고객 전송요구/동의)", "src", "마이데이터 표준 API (금융보안원 규격)"),
                Map.of("m", "GET", "path", "/v1/insurance/insurances", "nm", "보험 목록 조회", "src", "마이데이터 표준 API / 보험 업권"),
                Map.of("m", "POST", "path", "/v1/insurance/insurances/basic", "nm", "보험 기본정보 조회", "src", "마이데이터 표준 API / 보험 업권"),
                Map.of("m", "POST", "path", "/v1/insurance/insurances/contracts", "nm", "보험 특약(담보) 정보 조회", "src", "마이데이터 표준 API / 보험 업권"),
                Map.of("m", "GET", "path", "/aig/v1/products/{id}/coverages", "nm", "AIG 상품 담보 (약관/상품요약서 파싱 결과)", "src", "AIG 내부 API (구축)"),
                Map.of("m", "POST", "path", "/aig/v1/quotes", "nm", "보험료 계산 (청약시스템)", "src", "AIG 내부 API (구축)"));
    }

    JsonNode std(int age) {
        JsonNode S = mock.D.path("std");
        try { String v = jdbc.queryForList("SELECT setting_val::text FROM tb_setting WHERE setting_key = 'cov.std'", String.class).stream().findFirst().orElse(null); if (v != null) S = om.readTree(v); } catch (Exception ignored) {}
        return S.path(age >= 65 ? "65~" : age >= 50 ? "50~64" : "~49");
    }
    ArrayNode gaps(ArrayNode pol, JsonNode std) {
        ArrayNode g = om.createArrayNode();
        mock.D.path("codes").fields().forEachRemaining(e -> {
            String k = e.getKey(); if (!std.has(k) || std.path(k).asLong() == 0) return;
            long need = std.path(k).asLong(), amt = 0; int src = 0;
            for (JsonNode p : pol) for (JsonNode v : p.path("cov")) if (k.equals(v.path("code").asText())) { amt += v.path("amt").asLong(); src++; }
            String st = need == 1 ? (amt > 0 ? "충분" : "없음") : amt >= need ? "충분" : amt > 0 ? "부족" : "없음";
            g.addObject().put("k", k).put("name", e.getValue().asText()).put("amt", amt).put("need", need).put("st", st).put("src", src);
        });
        return g;
    }
    private JsonNode call(String custId, String ep, Supplier<JsonNode> f) {
        long t0 = System.currentTimeMillis();
        JsonNode r = f.get();
        int code = r.path("rsp_code").asText("00000").startsWith("404") ? 404 : 200;
        jdbc.update("INSERT INTO tb_api_call_log (target, endpoint, status_code, elapsed_ms, req_summary) VALUES ('MYDATA', ?, ?, ?, jsonb_build_object('cust', ?::text, 'gw', ?::text))", ep, code, (int) (System.currentTimeMillis() - t0), custId, gw.name());
        if (code >= 400) throw new IngestException(502, ep + " 응답 " + r.path("rsp_code").asText());
        return r;
    }
    private static String ymd(String s) { return s != null && s.length() == 8 ? LocalDate.parse(s, DateTimeFormatter.BASIC_ISO_DATE).toString() : s; }
    private void audit(String user, String role, String action, String target) { jdbc.update("INSERT INTO tb_audit_log (user_id, role_cd, action, target) VALUES (?,?,?,?)", user, role, action, target); }
}
