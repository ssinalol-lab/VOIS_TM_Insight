package com.powervoice.vois.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.powervoice.vois.ingest.IngestException;
import com.powervoice.vois.pipeline.QaService;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.regex.Pattern;

/**
 * 평가 기준/스크립트 관리. 버전 묶음(청약/미청약 평가 기준 + 실시간 필수 안내 + 상품별 표준 스크립트)을
 * 초안 작성 → 승인 요청 → 승인(게시) 또는 반려 순서로 관리한다. 게시된 버전부터 AI 평가 프롬프트와 실시간 필수 안내 점검에 쓰인다.
 * 변경은 QA/컴플라이언스 관리자와 시스템 관리자만. 모든 변경은 감사 로그.
 */
@RestController
@RequestMapping("/api/v1/rubric-sets")
public class RubricController {
    static final Set<String> EDITORS = Set.of("QA", "SYSADMIN");
    static final Set<String> APPROVERS = Set.of("QA 팀장", "컴플라이언스 팀장");
    static final Pattern VER = Pattern.compile("[A-Za-z0-9._-]{1,20}");
    static final Map<String, String> ST = Map.of("DRAFT", "초안", "PENDING", "승인 대기", "ACTIVE", "게시", "REJECTED", "반려", "ARCHIVED", "보관");
    private final JdbcTemplate jdbc;
    private final ObjectMapper om;
    private final QaService qa;
    public RubricController(JdbcTemplate jdbc, ObjectMapper om, QaService qa) { this.jdbc = jdbc; this.om = om; this.qa = qa; }

    /** 처음 기동 시: 지금 운영 중인 평가 기준/필수 안내/스크립트를 기본 버전(게시)으로 등록 */
    @EventListener(ApplicationReadyEvent.class)
    public void initBase() {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM tb_rubric_set", Integer.class);
        if (n != null && n > 0) return;
        String sale = qa.rubricIdFor("SUB"), tm = qa.rubricIdFor("NONSUB");
        Map<String, Object> r = jdbc.queryForMap("SELECT rubric_nm, version FROM tb_rubric WHERE rubric_id = ?", sale);
        ObjectNode d = om.createObjectNode();
        d.set("sale", items(sale)); d.set("tm", items(tm));
        ArrayNode must = d.putArray("must");
        jdbc.query("SELECT rule_id, rule_nm, prod_cd, pattern FROM tb_must_rule ORDER BY seq", rs -> {
            must.addObject().put("id", rs.getString(1)).put("n", rs.getString(2)).put("prod", rs.getString(3)).put("p", rs.getString(4)); });
        d.set("scripts", scripts());
        norm(d);
        jdbc.update("INSERT INTO tb_rubric_set (set_id, ver, set_nm, status, note, doc, created_by, approver, decided_by, decided_at, published_at, sale_rid, tm_rid) " +
                        "VALUES ('base', ?, ?, 'ACTIVE', '기본 평가 기준 (기존 TA 기준 이관)', ?::jsonb, 'QA 관리자', 'QA 팀장', 'system', now(), now(), ?, ?)",
                r.get("version"), r.get("rubric_nm"), d.toString(), sale, tm);
    }

    /** 배점 숫자 표기 통일 (20.0 → 20) — 변경 여부 비교용 */
    static JsonNode norm(JsonNode d) {
        for (String k : List.of("sale", "tm")) for (JsonNode i : d.path(k)) for (JsonNode c : i.path("c")) {
            double v = c.path("p").asDouble(0);
            if (c instanceof ObjectNode o) { if (v == Math.rint(v)) o.put("p", (long) v); else o.put("p", v); }
        }
        return d;
    }

    private ArrayNode items(String rid) {
        ArrayNode a = om.createArrayNode();
        for (QaService.Item i : qa.rubric(rid)) {
            ObjectNode o = a.addObject().put("id", i.id()).put("n", i.nm()).put("b", i.basis()).put("crit", i.crit());
            ArrayNode c = o.putArray("c");
            for (QaService.Check k : i.checks()) c.addObject().put("id", k.id()).put("l", k.nm()).put("p", k.pts());
        }
        return a;
    }
    private ArrayNode scripts() {
        ArrayNode a = om.createArrayNode();
        for (Map<String, Object> s : jdbc.queryForList("SELECT s.script_id, s.script_nm, s.prod_cd, p.prod_nm FROM tb_script s LEFT JOIN tb_product p ON p.prod_cd = s.prod_cd ORDER BY s.script_id")) {
            ObjectNode o = a.addObject().put("sid", (String) s.get("script_id")).put("nm", (String) s.get("script_nm")).put("prod", (String) s.get("prod_cd")).put("prodNm", (String) s.get("prod_nm"));
            ArrayNode sec = o.putArray("sec");
            jdbc.query("SELECT section_nm, topic, std_text FROM tb_script_section WHERE script_id = ? ORDER BY seq", rs -> {
                sec.addObject().put("t", rs.getString(1)).put("d", rs.getString(2)).put("x", rs.getString(3)); }, s.get("script_id"));
        }
        return a;
    }

    private Map<String, Object> row(Map<String, Object> m) {
        Map<String, Object> o = new LinkedHashMap<>(m);
        try { o.put("doc", om.readTree(String.valueOf(m.get("doc")))); } catch (Exception e) { o.put("doc", null); }
        o.put("status_nm", ST.get(m.get("status")));
        return o;
    }
    private static final String COLS = "set_id, ver, set_nm, status, base_ver, note, doc::text doc, created_by, created_at, updated_at, req_by, req_at, approver, decided_by, decided_at, published_at, reject_reason, sale_rid, tm_rid";
    private Map<String, Object> get(String id) {
        List<Map<String, Object>> l = jdbc.queryForList("SELECT " + COLS + " FROM tb_rubric_set WHERE set_id = ?", id);
        if (l.isEmpty()) throw new IngestException(404, "버전이 없습니다.");
        return row(l.get(0));
    }
    private String nm(String user) {
        return jdbc.queryForList("SELECT user_nm FROM tb_app_user WHERE user_id = ?", String.class, user).stream().findFirst().orElse(user);
    }
    private Map<String, Object> draftOnly(String id) {
        Map<String, Object> s = get(id);
        if (!"DRAFT".equals(s.get("status"))) throw new IngestException(409, "초안만 고칠 수 있습니다 (현재 " + s.get("status_nm") + ").");
        return s;
    }

    @GetMapping
    public Map<String, Object> list() {
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("sets", jdbc.queryForList("SELECT " + COLS + " FROM tb_rubric_set ORDER BY created_at DESC").stream().map(this::row).toList());
        o.put("active", jdbc.queryForList("SELECT set_id FROM tb_rubric_set WHERE status = 'ACTIVE' ORDER BY published_at DESC LIMIT 1", String.class).stream().findFirst().orElse(null));
        o.put("evaluated", jdbc.queryForObject("SELECT COUNT(*) FROM tb_ai_eval", Integer.class));
        return o;
    }

    /** 새 버전 초안: from(버전 id)이 없으면 게시 중인 버전에서 시작 */
    @PostMapping
    public Map<String, Object> create(@RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role, @RequestBody(required = false) Map<String, Object> b) {
        Hdr.need(role, EDITORS, "평가 기준은 QA/컴플라이언스 관리자와 시스템 관리자만 바꿀 수 있습니다.");
        String from = b == null ? null : (String) b.get("from");
        Map<String, Object> src = from != null ? get(from) : get(jdbc.queryForObject("SELECT set_id FROM tb_rubric_set WHERE status = 'ACTIVE' ORDER BY published_at DESC LIMIT 1", String.class));
        String root = String.valueOf(get("base").get("ver"));
        int k = jdbc.queryForObject("SELECT COUNT(*) FROM tb_rubric_set", Integer.class);
        String ver; do { ver = root + "-r" + k++; } while (jdbc.queryForObject("SELECT COUNT(*) FROM tb_rubric_set WHERE ver = ?", Integer.class, ver) > 0);
        String id = "r" + Long.toString(System.currentTimeMillis(), 36);
        String name = String.valueOf(src.get("set_nm")).replaceAll("\\s*v\\S+$", "") + " " + ver;
        jdbc.update("INSERT INTO tb_rubric_set (set_id, ver, set_nm, status, base_ver, note, doc, created_by) VALUES (?,?,?,'DRAFT',?,?,?::jsonb,?)",
                id, ver, name, src.get("ver"), from != null ? src.get("ver") + " 기준에서 시작" : "", String.valueOf(src.get("doc")), nm(user));
        Hdr.audit(jdbc, user, role, "평가 기준 초안 작성", ver);
        return get(id);
    }

    @PutMapping("/{id}")
    public Map<String, Object> save(@PathVariable String id, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role, @RequestBody Map<String, Object> b) {
        Hdr.need(role, EDITORS, "평가 기준은 QA/컴플라이언스 관리자와 시스템 관리자만 바꿀 수 있습니다.");
        draftOnly(id);
        String ver = Hdr.req(b.get("ver"), "버전을 적어 주세요.");
        if (!VER.matcher(ver).matches()) throw new IngestException(400, "버전은 영문/숫자/./-/_ 20자 이내로 적어 주세요.");
        if (jdbc.queryForObject("SELECT COUNT(*) FROM tb_rubric_set WHERE ver = ? AND set_id <> ?", Integer.class, ver, id) > 0) throw new IngestException(409, "이미 있는 버전 번호입니다.");
        JsonNode doc = om.valueToTree(b.get("doc"));
        if (doc != null) norm(doc);
        if (doc == null || !doc.path("sale").isArray() || !doc.path("tm").isArray() || !doc.path("must").isArray()) throw new IngestException(400, "기준 내용 형식이 올바르지 않습니다.");
        jdbc.update("UPDATE tb_rubric_set SET ver = ?, set_nm = ?, note = ?, doc = ?::jsonb, updated_at = now() WHERE set_id = ?",
                ver, Hdr.req(b.get("name"), "기준 이름을 적어 주세요."), Objects.toString(b.get("note"), ""), doc.toString(), id);
        return get(id);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> discard(@PathVariable String id, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role) {
        Hdr.need(role, EDITORS, "권한이 없습니다.");
        Map<String, Object> s = draftOnly(id);
        jdbc.update("DELETE FROM tb_rubric_set WHERE set_id = ?", id);
        Hdr.audit(jdbc, user, role, "평가 기준 초안 삭제", String.valueOf(s.get("ver")));
        return Map.of("ok", true);
    }

    static double total(JsonNode R) { double t = 0; for (JsonNode i : R) for (JsonNode c : i.path("c")) t += c.path("p").asDouble(0); return t; }

    /** 승인 요청 전 점검 (HTML 데모와 같은 규칙) */
    List<String> validate(Map<String, Object> s) {
        JsonNode d = (JsonNode) s.get("doc");
        List<String> err = new ArrayList<>();
        if (Objects.toString(s.get("note"), "").isBlank()) err.add("변경 사유를 적어 주세요.");
        if (total(d.path("sale")) != 100) err.add("청약 콜 기준 합계가 100점이 아닙니다 (" + fmt(total(d.path("sale"))) + "점).");
        if (total(d.path("tm")) != 100) err.add("미청약 콜 기준 합계가 100점이 아닙니다 (" + fmt(total(d.path("tm"))) + "점).");
        Set<String> ids = new HashSet<>();
        for (String k : List.of("sale", "tm")) for (JsonNode i : d.path(k)) {
            if (i.path("n").asText("").isBlank() || i.path("c").isEmpty()) err.add("비어 있는 항목명/체크 포인트가 있습니다.");
            if (!ids.add(k + ":" + i.path("id").asText())) err.add("평가 항목 ID가 겹칩니다: " + i.path("id").asText());
            Set<String> cids = new HashSet<>();
            for (JsonNode c : i.path("c")) {
                if (c.path("l").asText("").isBlank()) err.add("비어 있는 항목명/체크 포인트가 있습니다.");
                if (!cids.add(c.path("id").asText())) err.add("체크 포인트 ID가 겹칩니다: " + i.path("n").asText());
                if (c.path("p").asDouble(-1) < 0) err.add("배점은 0점 이상이어야 합니다.");
            }
        }
        for (JsonNode m : d.path("must")) {
            if (m.path("n").asText("").isBlank()) err.add("비어 있는 필수 안내가 있습니다.");
            try { Pattern.compile(m.path("p").asText("")); } catch (Exception e) { err.add("필수 안내 인식 표현 형식 오류: " + m.path("n").asText()); }
        }
        if (jdbc.queryForObject("SELECT COUNT(*) FROM tb_rubric WHERE version = ?", Integer.class, s.get("ver")) > 0) err.add("이미 게시된 적 있는 버전 번호입니다.");
        Map<String, Object> act = get(jdbc.queryForObject("SELECT set_id FROM tb_rubric_set WHERE status = 'ACTIVE' ORDER BY published_at DESC LIMIT 1", String.class));
        if (act.get("doc").equals(d)) err.add("바뀐 내용이 없습니다.");
        return err.stream().distinct().toList();
    }
    static String fmt(double v) { return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v); }

    @PostMapping("/{id}/request")
    public Map<String, Object> request(@PathVariable String id, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role, @RequestBody(required = false) Map<String, Object> b) {
        Hdr.need(role, EDITORS, "권한이 없습니다.");
        if (b != null && b.get("doc") != null) save(id, user, role, b);
        Map<String, Object> s = draftOnly(id);
        List<String> err = validate(s);
        if (!err.isEmpty()) throw new IngestException(400, err.get(0));
        jdbc.update("UPDATE tb_rubric_set SET status = 'PENDING', req_by = ?, req_at = now(), updated_at = now() WHERE set_id = ?", nm(user), id);
        Hdr.audit(jdbc, user, role, "평가 기준 승인 요청", s.get("ver") + " / " + s.get("note"));
        return get(id);
    }

    @PostMapping("/{id}/reject")
    public Map<String, Object> reject(@PathVariable String id, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role, @RequestBody Map<String, Object> b) {
        Hdr.need(role, EDITORS, "권한이 없습니다.");
        Map<String, Object> s = pending(id);
        String why = Hdr.req(b.get("reason"), "반려 사유를 적어 주세요.");
        jdbc.update("UPDATE tb_rubric_set SET status = 'REJECTED', approver = ?, decided_by = ?, decided_at = now(), reject_reason = ?, updated_at = now() WHERE set_id = ?", approver(b), nm(user), why, id);
        Hdr.audit(jdbc, user, role, "평가 기준 반려", s.get("ver") + " / " + why);
        return get(id);
    }
    private Map<String, Object> pending(String id) {
        Map<String, Object> s = get(id);
        if (!"PENDING".equals(s.get("status"))) throw new IngestException(409, "승인 대기 중인 버전이 아닙니다.");
        return s;
    }
    private static String approver(Map<String, Object> b) {
        String a = Objects.toString(b.get("approver"), "QA 팀장");
        if (!APPROVERS.contains(a)) throw new IngestException(400, "승인자는 QA 팀장 또는 컴플라이언스 팀장입니다.");
        return a;
    }

    /** 승인 = 게시: 평가 기준(SALE-/TM-{ver}), 필수 안내, 표준 스크립트를 운영 테이블에 반영하고 이전 게시 버전은 보관 */
    @PostMapping("/{id}/approve")
    @Transactional
    public Map<String, Object> approve(@PathVariable String id, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role, @RequestBody Map<String, Object> b) {
        Hdr.need(role, EDITORS, "권한이 없습니다.");
        Map<String, Object> s = pending(id);
        String ap = approver(b);
        String ver = (String) s.get("ver"), name = (String) s.get("set_nm");
        JsonNode d = (JsonNode) s.get("doc");
        String sale = "SALE-" + ver, tm = "TM-" + ver;
        String tmName = name.contains("미청약") ? name : name.contains("청약 콜") ? name.replace("청약 콜", "미청약 콜") : name + " (미청약)";
        jdbc.update("UPDATE tb_rubric SET status = 'RETIRED' WHERE status = 'ACTIVE'");
        writeRubric(sale, name, "SUB", ver, d.path("sale"));
        writeRubric(tm, tmName, "NONSUB", ver, d.path("tm"));
        jdbc.update("DELETE FROM tb_must_rule");
        int q = 1;
        Set<String> used = new HashSet<>();
        for (JsonNode m : d.path("must")) {
            String rid = m.path("id").asText("");
            if (rid.isBlank() || rid.length() > 20 || !used.add(rid)) { rid = "M" + q; while (!used.add(rid)) rid = rid + "_"; }
            String prod = m.path("prod").isTextual() && !m.path("prod").asText().isBlank() ? m.path("prod").asText() : null;
            jdbc.update("INSERT INTO tb_must_rule (rule_id, seq, rule_nm, prod_cd, pattern, set_ver) VALUES (?,?,?,?,?,?)", rid, q++, m.path("n").asText(), prod, m.path("p").asText(), ver);
        }
        for (JsonNode sc : d.path("scripts")) {
            String sid = sc.path("sid").asText();
            if (jdbc.queryForObject("SELECT COUNT(*) FROM tb_script WHERE script_id = ?", Integer.class, sid) == 0) continue;
            jdbc.update("DELETE FROM tb_script_section WHERE script_id = ?", sid);
            int k = 1;
            for (JsonNode x : sc.path("sec"))
                jdbc.update("INSERT INTO tb_script_section (script_id, seq, section_nm, topic, std_text) VALUES (?,?,?,?,?)", sid, k++, x.path("t").asText(""), x.path("d").asText(""), x.path("x").asText(""));
            jdbc.update("UPDATE tb_script SET version = ?, valid_from = CURRENT_DATE, status = '운영' WHERE script_id = ?", ver, sid);
        }
        jdbc.update("UPDATE tb_rubric_set SET status = 'ARCHIVED', updated_at = now() WHERE status = 'ACTIVE'");
        jdbc.update("UPDATE tb_rubric_set SET status = 'ACTIVE', approver = ?, decided_by = ?, decided_at = now(), published_at = now(), sale_rid = ?, tm_rid = ?, updated_at = now() WHERE set_id = ?", ap, nm(user), sale, tm, id);
        Hdr.audit(jdbc, user, role, "평가 기준 게시", ver + " / 승인 " + ap);
        return get(id);
    }
    private void writeRubric(String rid, String nm, String type, String ver, JsonNode R) {
        jdbc.update("INSERT INTO tb_rubric (rubric_id, rubric_nm, call_type, version, status, valid_from) VALUES (?,?,?,?, 'ACTIVE', CURRENT_DATE)", rid, nm, type, ver);
        int s = 1;
        for (JsonNode i : R) {
            jdbc.update("INSERT INTO tb_rubric_item (rubric_id, item_id, seq, item_nm, basis, critical_yn, max_pts) VALUES (?,?,?,?,?,?,?)",
                    rid, i.path("id").asText(), s++, i.path("n").asText(), i.path("b").asText(""), i.path("crit").asBoolean(false), total(om.createArrayNode().add(i)));
            int k = 1;
            for (JsonNode c : i.path("c"))
                jdbc.update("INSERT INTO tb_rubric_check (rubric_id, item_id, check_id, seq, check_nm, pts) VALUES (?,?,?,?,?,?)", rid, i.path("id").asText(), c.path("id").asText(), k++, c.path("l").asText(), c.path("p").asDouble(0));
        }
    }

    static List<QaService.Item> toItems(JsonNode R) {
        List<QaService.Item> o = new ArrayList<>();
        for (JsonNode i : R) {
            List<QaService.Check> c = new ArrayList<>();
            for (JsonNode k : i.path("c")) c.add(new QaService.Check(k.path("id").asText(), k.path("l").asText(), k.path("p").asDouble(0)));
            o.add(new QaService.Item(i.path("id").asText(), i.path("n").asText(), i.path("b").asText(""), i.path("crit").asBoolean(false), c));
        }
        return o;
    }

    /** 미리 재평가: 이미 AI 평가된 콜(최대 5건)을 이 초안 기준으로 실제 AI가 다시 평가. 저장된 결과는 바꾸지 않는다 */
    @PostMapping("/{id}/preview")
    public Map<String, Object> preview(@PathVariable String id, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role, @RequestBody(required = false) Map<String, Object> b) {
        Hdr.need(role, EDITORS, "권한이 없습니다.");
        if (!qa.available()) throw new IngestException(503, "AI 엔진이 연결되어 있지 않습니다.");
        Map<String, Object> s = get(id);
        JsonNode d = b != null && b.get("doc") != null ? om.valueToTree(b.get("doc")) : (JsonNode) s.get("doc");
        String name = b != null && b.get("name") != null ? String.valueOf(b.get("name")) : (String) s.get("set_nm");
        String ver = b != null && b.get("ver") != null ? String.valueOf(b.get("ver")) : (String) s.get("ver");
        List<Map<String, Object>> calls = jdbc.queryForList("SELECT e.call_id, e.rubric_id, c.call_type, c.prod_cd, c.score FROM tb_ai_eval e JOIN tb_call c ON c.call_id = e.call_id ORDER BY e.evaluated_at DESC LIMIT 5");
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> c : calls) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("call_id", c.get("call_id")); r.put("old", c.get("score")); r.put("old_rubric", c.get("rubric_id"));
            boolean sub = !"NONSUB".equals(c.get("call_type"));
            JsonNode sc = null;
            for (JsonNode x : d.path("scripts")) if (x.path("prod").asText().equals(c.get("prod_cd"))) { sc = x; break; }
            List<QaService.Sec> sec = new ArrayList<>();
            if (sc != null) for (JsonNode x : sc.path("sec")) sec.add(new QaService.Sec(x.path("t").asText(""), x.path("d").asText(""), x.path("x").asText("")));
            String nmv = sub ? name : (name.contains("청약 콜") ? name.replace("청약 콜", "미청약 콜") : name);
            try {
                r.put("new", qa.previewScore((String) c.get("call_id"), new QaService.Override(nmv, toItems(d.path(sub ? "sale" : "tm")), sc == null ? null : sc.path("nm").asText(), ver, sec)));
            } catch (Exception e) { r.put("err", Objects.toString(e.getMessage(), "오류").substring(0, Math.min(80, Objects.toString(e.getMessage(), "오류").length()))); }
            rows.add(r);
        }
        Hdr.audit(jdbc, user, role, "평가 기준 미리 재평가", ver + " " + rows.size() + "건");
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("rows", rows); o.put("at", java.time.OffsetDateTime.now(Hdr.KST).toString());
        return o;
    }
}
