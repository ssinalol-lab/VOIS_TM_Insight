package com.powervoice.vois.cov;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.Map;
import java.util.UUID;

/** 가상 응답 서버 (resources/cov/mydata_mock.json). 가상 보험사/가상 고객만 있음. */
@Component
public class MockMydataGateway implements MydataGateway {
    private final ObjectMapper om;
    private final JdbcTemplate jdbc;
    final JsonNode D;

    public MockMydataGateway(ObjectMapper om, JdbcTemplate jdbc) throws Exception {
        this.om = om; this.jdbc = jdbc;
        try (InputStream in = new ClassPathResource("cov/mydata_mock.json").getInputStream()) { D = om.readTree(in); }
    }
    @Override public String name() { return "MOCK"; }
    private JsonNode pol(String c, String n) { for (JsonNode p : D.path("policies").path(c)) if (p.path("insu_num").asText().equals(n)) return p; return null; }

    @Override public JsonNode token(String c) {
        return om.createObjectNode().put("token_type", "Bearer").put("access_token", "demo-" + UUID.randomUUID().toString().substring(0, 8)).put("expires_in", 7776000).put("scope", "insurance.list insurance.basic insurance.contract");
    }
    @Override public JsonNode insurances(String c) {
        ObjectNode o = om.createObjectNode().put("rsp_code", "00000").put("rsp_msg", "정상");
        ArrayNode l = o.putArray("insu_list");
        for (JsonNode p : D.path("policies").path(c)) l.addObject().put("insu_num", p.path("insu_num").asText()).put("org_code", p.path("org").asText()).put("is_consent", true)
                .put("prod_name", p.path("prod_name").asText()).put("insu_type", p.path("insu_type").asText()).put("insu_status", p.path("insu_status").asText());
        o.put("insu_cnt", l.size());
        return o;
    }
    @Override public JsonNode basic(String c, String n) {
        JsonNode p = pol(c, n); if (p == null) return om.createObjectNode().put("rsp_code", "40402");
        return om.createObjectNode().put("rsp_code", "00000").put("insu_num", n).put("issue_date", p.path("issue_date").asText()).put("exp_date", p.path("exp_date").asText())
                .put("is_renewable", p.path("is_renewable").asBoolean()).put("pay_amt", p.path("pay_amt").asLong()).put("currency_code", "KRW").put("insurer_name", p.path("insurer").asText());
    }
    @Override public JsonNode contracts(String c, String n) {
        JsonNode p = pol(c, n); if (p == null) return om.createObjectNode().put("rsp_code", "40402");
        ObjectNode o = om.createObjectNode().put("rsp_code", "00000").put("insu_num", n);
        o.set("contract_list", p.path("contracts")); o.put("contract_cnt", p.path("contracts").size());
        return o;
    }
    @Override public JsonNode aigCoverages(String prod) {
        Map<String, Object> r = jdbc.queryForMap("SELECT prod_nm, prod_fact FROM tb_product WHERE prod_cd = ?", prod);
        ObjectNode o = om.createObjectNode().put("product_id", prod).put("product_name", (String) r.get("prod_nm")).put("source", "약관/상품요약서 파싱 (AIG 홈페이지 공시 기준)").put("notice", (String) r.get("prod_fact"));
        ArrayNode a = o.putArray("coverages");
        for (JsonNode k : D.path("aigCoverages").path(prod)) a.addObject().put("std_code", k.asText()).put("name", D.path("codes").path(k.asText()).asText());
        return o;
    }
    @Override public JsonNode quote(String c, String prod) {
        Map<String, Object> cu = jdbc.queryForMap("SELECT age, sex FROM tb_customer WHERE cust_id = ?", c);
        if ("cancer".equals(prod) && ((Number) cu.get("age")).intValue() == 40 && "M".equals(String.valueOf(cu.get("sex")).trim()))
            return om.createObjectNode().put("status", "PUBLIC_EXAMPLE").put("monthly_premium", 24103).put("basis", "AIG 홈페이지 공시 가입 예시 (40세 남성)");
        return om.createObjectNode().put("status", "NOT_CONNECTED").putNull("monthly_premium").put("basis", "구축 시 청약시스템 보험료 계산 API 결과를 표시합니다");
    }
}
