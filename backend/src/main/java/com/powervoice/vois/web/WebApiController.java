package com.powervoice.vois.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.powervoice.vois.ingest.IngestException;
import com.powervoice.vois.ingest.IngestMeta;
import com.powervoice.vois.ingest.IngestService;
import com.powervoice.vois.pipeline.HoldException;
import com.powervoice.vois.pipeline.QaService;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 웹 화면(React)용 API. 인증 연동 전까지 사용자/역할은 X-User / X-Role 헤더 (SSO 연동 시 토큰으로 교체).
 * 역할: QA(QA/컴플라이언스), CENTER(센터장), LEADER(팀장), AGENT(상담사), PARTNER(협력사 관리자), SYSADMIN(시스템 관리자)
 */
@RestController
@RequestMapping("/api/v1")
public class WebApiController {
    private static final Set<String> V = Set.of("Y", "P", "N", "NA");
    private final JdbcTemplate jdbc;
    private final IngestService ingest;
    private final QaService qa;
    private final ObjectMapper om;

    public WebApiController(JdbcTemplate jdbc, IngestService ingest, QaService qa, ObjectMapper om) {
        this.jdbc = jdbc; this.ingest = ingest; this.qa = qa; this.om = om;
    }

    /** 로그인 선택용: 역할/센터/팀/사용자 */
    @GetMapping("/login/options")
    public Map<String, Object> loginOptions() {
        return Map.of(
                "centers", jdbc.queryForList("SELECT center_id, center_nm, center_kind FROM tb_center WHERE use_yn ORDER BY center_id"),
                "teams", jdbc.queryForList("SELECT team_id, center_id, team_nm FROM tb_team WHERE use_yn ORDER BY team_id"),
                "users", jdbc.queryForList("SELECT u.user_id, u.user_nm, u.role_cd, u.center_id, u.team_id, u.agent_id FROM tb_app_user u WHERE u.use_yn ORDER BY u.role_cd, u.user_id"));
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody Map<String, String> b) {
        List<Map<String, Object>> u = jdbc.queryForList("SELECT u.user_id, u.user_nm, u.role_cd, u.center_id, u.team_id, u.agent_id, c.center_nm, t.team_nm FROM tb_app_user u " +
                "LEFT JOIN tb_center c ON c.center_id = u.center_id LEFT JOIN tb_team t ON t.team_id = u.team_id WHERE u.user_id = ? AND u.use_yn", b.get("userId"));
        if (u.isEmpty()) throw new IngestException(404, "사용자가 없습니다.");
        jdbc.update("UPDATE tb_app_user SET last_login_at = now() WHERE user_id = ?", b.get("userId"));
        audit(b.get("userId"), (String) u.get(0).get("role_cd"), "로그인 (SSO/MFA 시연)", null);
        return u.get(0);
    }

    /** 검증 대기 (실제 분석 콜 먼저) */
    @GetMapping("/review-queue")
    public List<Map<String, Object>> queue(@RequestParam(defaultValue = "200") int limit, @RequestParam(required = false) String teamId) {
        return jdbc.queryForList("SELECT q.*, a.display_nm agent_nm, a.team_id, t.team_nm, p.prod_nm FROM v_review_queue q JOIN tb_agent a ON a.agent_id = q.agent_id " +
                "JOIN tb_team t ON t.team_id = a.team_id LEFT JOIN tb_product p ON p.prod_cd = q.prod_cd WHERE (?::text IS NULL OR a.team_id = ?) " +
                "ORDER BY (q.data_src IN ('GW','UPLOAD','SEED') AND q.ai_done) DESC, q.risk_nm IS NULL, q.elder_yn DESC, q.conf NULLS LAST, q.call_start_at DESC LIMIT ?", teamId, teamId, Math.min(limit, 1000));
    }

    /** 상담사별 콜 (내 상담이력) */
    @GetMapping("/agents/{agentId}/calls")
    public List<Map<String, Object>> agentCalls(@PathVariable String agentId) {
        return jdbc.queryForList("SELECT c.call_id, c.data_src, c.call_type, c.call_start_at, c.dur_sec, c.score, c.risk_nm, c.status, p.prod_nm, (e.call_id IS NOT NULL) ai_done, r.result review " +
                "FROM tb_call c LEFT JOIN tb_ai_eval e ON e.call_id = c.call_id LEFT JOIN tb_product p ON p.prod_cd = c.prod_cd LEFT JOIN tb_qa_review r ON r.call_id = c.call_id " +
                "WHERE c.agent_id = ? AND c.call_type <> 'LIVE' AND c.data_src <> 'MOCK' ORDER BY c.call_start_at DESC", agentId);
    }

    /** 콜 상세: 메타, 전사, 녹취, AI 평가(체크 포인트별 AI 판정 + 현재 조정), 처리 이력 */
    @GetMapping("/calls/{callId}")
    public Map<String, Object> call(@PathVariable String callId) {
        List<Map<String, Object>> c = jdbc.queryForList("SELECT c.*, a.display_nm agent_nm, t.team_nm, p.prod_nm FROM tb_call c JOIN tb_agent a ON a.agent_id = c.agent_id " +
                "JOIN tb_team t ON t.team_id = a.team_id LEFT JOIN tb_product p ON p.prod_cd = c.prod_cd WHERE c.call_id = ?", callId);
        if (c.isEmpty()) throw new IngestException(404, "콜이 없습니다.");
        Map<String, Object> o = new LinkedHashMap<>(c.get(0));
        o.put("utterances", jdbc.queryForList("SELECT seq, speaker, start_ms, end_ms, text_masked, syl_rate FROM tb_utterance WHERE call_id = ? ORDER BY seq", callId));
        o.put("recordings", jdbc.queryForList("SELECT r.rec_role, o.fmt, o.codec, o.sample_rate, o.channels, o.duration_sec, r.judge::text judge FROM tb_recording r JOIN tb_media_object o ON o.media_id = r.media_id WHERE r.call_id = ? ORDER BY r.rec_role", callId));
        List<Map<String, Object>> ev = jdbc.queryForList("SELECT call_id, rubric_id, engine, model, ai_total, conf, summary, outcome, reason, speech_rate, fut_kind, fut_level, fut_why, evaluated_at FROM tb_ai_eval WHERE call_id = ?", callId);
        if (!ev.isEmpty()) {
            Map<String, Object> e = new LinkedHashMap<>(ev.get(0));
            String rid = (String) e.get("rubric_id");
            List<Map<String, Object>> items = new ArrayList<>();
            for (Map<String, Object> it : jdbc.queryForList("SELECT item_id, item_nm, basis, critical_yn, max_pts FROM tb_rubric_item WHERE rubric_id = ? ORDER BY seq", rid)) {
                Map<String, Object> i = new LinkedHashMap<>(it);
                i.put("checks", jdbc.queryForList("SELECT k.check_id, k.check_nm, k.pts, x.verdict ai_verdict, x.got_pts, x.evidence, x.note, x.item_conf, " +
                        "(SELECT to_verdict FROM tb_qa_adjust d WHERE d.call_id = x.call_id AND d.item_id = k.item_id AND d.check_id = k.check_id AND d.current_yn ORDER BY adjusted_at DESC LIMIT 1) adj_verdict " +
                        "FROM tb_rubric_check k LEFT JOIN tb_ai_eval_check x ON x.call_id = ? AND x.item_id = k.item_id AND x.check_id = k.check_id " +
                        "WHERE k.rubric_id = ? AND k.item_id = ? ORDER BY k.seq", callId, rid, it.get("item_id")).stream().map(r -> {
                            Map<String, Object> m = new LinkedHashMap<>(r);
                            try { m.put("evidence", r.get("evidence") == null ? List.of() : Arrays.asList((Integer[]) ((java.sql.Array) r.get("evidence")).getArray())); } catch (Exception ex) { m.put("evidence", List.of()); }
                            return m; }).toList());
                items.add(i);
            }
            e.put("items", items);
            e.put("cust", jdbc.queryForList("SELECT persona, interest, pain, objection, drop_seq, answers::text answers FROM tb_cust_profile WHERE call_id = ?", callId).stream().findFirst().map(r -> {
                Map<String, Object> m = new LinkedHashMap<>(r);
                for (String k : List.of("interest", "pain", "objection")) try { m.put(k, r.get(k) == null ? List.of() : Arrays.asList((String[]) ((java.sql.Array) r.get(k)).getArray())); } catch (Exception ex) { m.put(k, List.of()); }
                return m; }).orElse(null));
            e.put("adjustHist", jdbc.queryForList("SELECT item_id, check_id, from_verdict, to_verdict, reason, src, adjusted_by, adjusted_at, current_yn FROM tb_qa_adjust WHERE call_id = ? ORDER BY adjusted_at DESC", callId));
            o.put("eval", e);
        }
        o.put("review", jdbc.queryForList("SELECT result, memo, reviewed_by, reviewed_at FROM tb_qa_review WHERE call_id = ?", callId).stream().findFirst().orElse(null));
        o.put("jobs", jdbc.queryForList("SELECT job_id, channel, status, stage, retry_cnt, err_msg, received_at, done_at, elapsed_ms FROM tb_ingest_job WHERE call_id = ? ORDER BY received_at DESC", callId));
        o.put("jobLog", jdbc.queryForList("SELECT l.stage, l.level, l.msg, l.at FROM tb_ingest_job_log l JOIN tb_ingest_job j ON j.job_id = l.job_id WHERE j.call_id = ? ORDER BY l.log_id", callId));
        o.remove("mock_meta");
        return o;
    }

    /** AI 평가 바로 실행 (검증 화면 'AI 평가 실행') */
    @PostMapping("/calls/{callId}/evaluate")
    public Map<String, Object> evaluate(@PathVariable String callId, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role) throws Exception {
        int n = jdbc.queryForObject("SELECT COUNT(*) FROM tb_utterance WHERE call_id = ?", Integer.class, callId);
        if (n == 0) throw new IngestException(409, "전사가 없습니다. 배치 처리(STT)가 끝난 뒤 실행하세요.");
        try {
            double s = qa.evaluate(callId);
            audit(user, role, "AI 평가 실행", callId);
            return Map.of("callId", callId, "score", s);
        } catch (HoldException h) { throw new IngestException(503, h.getMessage()); }
    }

    /** 평가자 조정: 체크 포인트 판정 변경 (사유 필수, 원판정 보존, 이력) */
    @PostMapping("/calls/{callId}/adjust")
    @Transactional
    public Map<String, Object> adjust(@PathVariable String callId, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role,
                                      @RequestBody Map<String, String> b) {
        if (!Set.of("QA", "LEADER", "CENTER", "SYSADMIN").contains(role)) throw new IngestException(403, "평가 조정 권한이 없습니다.");
        String item = b.get("itemId"), chk = b.get("checkId"), to = b.get("verdict"), reason = Objects.toString(b.get("reason"), "").trim();
        if (!V.contains(to)) throw new IngestException(400, "판정은 Y/P/N/NA 중 하나입니다.");
        if (reason.isEmpty()) throw new IngestException(400, "수정 사유를 입력하세요.");
        List<String> ai = jdbc.queryForList("SELECT verdict FROM tb_ai_eval_check WHERE call_id = ? AND item_id = ? AND check_id = ?", String.class, callId, item, chk);
        if (ai.isEmpty()) throw new IngestException(404, "AI 평가 결과가 없습니다.");
        String from = jdbc.queryForList("SELECT to_verdict FROM tb_qa_adjust WHERE call_id = ? AND item_id = ? AND check_id = ? AND current_yn ORDER BY adjusted_at DESC LIMIT 1", String.class, callId, item, chk).stream().findFirst().orElse(ai.get(0));
        jdbc.update("UPDATE tb_qa_adjust SET current_yn = false WHERE call_id = ? AND item_id = ? AND check_id = ? AND current_yn", callId, item, chk);
        jdbc.update("INSERT INTO tb_qa_adjust (call_id, item_id, check_id, from_verdict, to_verdict, reason, src, adjusted_by, current_yn) VALUES (?,?,?,?,?,?, 'QA', ?, true)", callId, item, chk, from, to, reason, user);
        double s = qa.rescore(callId);
        audit(user, role, "평가 조정", callId + " " + item + "/" + chk + " " + from + " → " + to + " / " + reason);
        return Map.of("callId", callId, "score", s);
    }

    /** 검증 확정 */
    @PostMapping("/calls/{callId}/review")
    public Map<String, Object> review(@PathVariable String callId, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role,
                                      @RequestBody Map<String, String> b) {
        if (!Set.of("QA", "LEADER", "CENTER", "SYSADMIN").contains(role)) throw new IngestException(403, "검증 권한이 없습니다.");
        String res = b.getOrDefault("result", "CONFIRMED");
        jdbc.update("INSERT INTO tb_qa_review (call_id, result, memo, reviewed_by) VALUES (?,?,?,?) ON CONFLICT (call_id) DO UPDATE SET result = EXCLUDED.result, memo = EXCLUDED.memo, reviewed_by = EXCLUDED.reviewed_by, reviewed_at = now()",
                callId, res, b.get("memo"), user);
        jdbc.update("UPDATE tb_call SET status = 'CONFIRMED', updated_at = now() WHERE call_id = ?", callId);
        audit(user, role, "검증 확정", callId + " " + res);
        return Map.of("callId", callId, "result", res);
    }

    /** 녹취 파일 분석: 화면 업로드 → GW 수신과 같은 큐 (channel UPLOAD) */
    @PostMapping(value = "/uploads", consumes = "multipart/form-data")
    public ResponseEntity<?> upload(@RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role,
                                    @RequestPart("file") MultipartFile file, @RequestParam String agentId, @RequestParam(required = false) String prodCd,
                                    @RequestParam(defaultValue = "SUB") String callType, @RequestParam(required = false) Integer custAge) throws Exception {
        if (!Set.of("QA", "SYSADMIN", "LEADER", "CENTER").contains(role)) throw new IngestException(403, "업로드 권한이 없습니다.");
        String d = LocalDate.now(ZoneId.of("Asia/Seoul")).format(DateTimeFormatter.BASIC_ISO_DATE);
        String callId = "UP-" + d + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        var r = ingest.ingest(file.getBytes(), file.getOriginalFilename(), new IngestMeta(callId, file.getOriginalFilename(), agentId, prodCd, callType, null, null, custAge, null, "UPLOAD", null));
        audit(user, role, "녹취 파일 분석 업로드", r.callId() + " " + file.getOriginalFilename());
        return ResponseEntity.status(r.duplicate() ? 200 : 202).body(r);
    }

    @GetMapping("/agents")
    public List<Map<String, Object>> agents(@RequestParam(required = false) String teamId) {
        return jdbc.queryForList("SELECT a.agent_id, a.display_nm, a.team_id, t.team_nm, q.qa_blend, q.real_n FROM tb_agent a JOIN tb_team t ON t.team_id = a.team_id " +
                "LEFT JOIN v_agent_qa q ON q.agent_id = a.agent_id WHERE (?::text IS NULL OR a.team_id = ?) ORDER BY a.agent_no", teamId, teamId);
    }
    @GetMapping("/products")
    public List<Map<String, Object>> products() { return jdbc.queryForList("SELECT prod_cd, prod_nm FROM tb_product WHERE use_yn ORDER BY prod_cd"); }

    private void audit(String user, String role, String action, String target) {
        jdbc.update("INSERT INTO tb_audit_log (user_id, role_cd, action, target) VALUES (?,?,?,?)", user, role, action, target);
    }
}
