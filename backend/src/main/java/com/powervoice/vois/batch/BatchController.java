package com.powervoice.vois.batch;

import com.powervoice.vois.ingest.IngestException;
import com.powervoice.vois.pipeline.BatchScheduler;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * 배치 스케줄 설정/운영 API (화면: 시스템 관리 > 배치 스케줄).
 * 변경은 시스템 관리자(ADMIN)만, 변경 사유 필수, 변경 이력 + 감사 로그 기록. QA 등은 조회만.
 * 인증 연동 전까지 사용자/역할은 헤더 X-User / X-Role 로 받는다(SSO 연동 시 토큰에서 꺼냄).
 */
@RestController
@RequestMapping("/api/v1/batch")
public class BatchController {
    private static final Map<String, String> LABEL = new LinkedHashMap<>();
    static {
        LABEL.put("active_yn", "운영"); LABEL.put("night_start", "정기 배치 시작"); LABEL.put("night_end", "정기 배치 종료");
        LABEL.put("goal_time", "완료 목표"); LABEL.put("micro_every_min", "수시 처리 주기(분)"); LABEL.put("day_from", "수시 처리 시작");
        LABEL.put("day_to", "수시 처리 종료"); LABEL.put("par_day", "동시 처리 수(상담 시간)"); LABEL.put("par_night", "동시 처리 수(야간)");
        LABEL.put("prio_sub", "청약 우선"); LABEL.put("prio_elder", "고령자 우선"); LABEL.put("retry_max", "재시도 횟수");
        LABEL.put("retry_gap_min", "재시도 간격(분)"); LABEL.put("holiday_mode", "휴일 처리");
    }
    private final JdbcTemplate jdbc;
    private final BatchScheduler scheduler;
    public BatchController(JdbcTemplate jdbc, BatchScheduler scheduler) { this.jdbc = jdbc; this.scheduler = scheduler; }

    @GetMapping("/schedule")
    public Map<String, Object> schedule() {
        Map<String, Object> s = new LinkedHashMap<>(jdbc.queryForMap("SELECT * FROM tb_batch_schedule WHERE schedule_id = 'MAIN'"));
        s.replaceAll((k, v) -> v instanceof java.sql.Time t ? t.toLocalTime().toString() : v);
        s.put("hist", jdbc.queryForList("SELECT diff, reason, changed_by, changed_at FROM tb_batch_schedule_hist WHERE schedule_id = 'MAIN' ORDER BY changed_at DESC LIMIT 30"));
        return s;
    }

    /** body: { "changes": { "par_day": 2, ... }, "reason": "..." } */
    @PutMapping("/schedule")
    @Transactional
    public Map<String, Object> update(@RequestHeader(value = "X-User", defaultValue = "") String user,
                                      @RequestHeader(value = "X-Role", defaultValue = "") String role,
                                      @RequestBody Map<String, Object> body) {
        admin(role);
        String reason = Objects.toString(body.get("reason"), "").trim();
        if (reason.isEmpty()) throw new IngestException(400, "변경 사유를 입력하세요.");
        @SuppressWarnings("unchecked") Map<String, Object> ch = (Map<String, Object>) body.getOrDefault("changes", Map.of());
        Map<String, Object> cur = schedule();
        List<String> diff = new ArrayList<>();
        for (var e : ch.entrySet()) {
            String k = e.getKey();
            if (!LABEL.containsKey(k)) throw new IngestException(400, "알 수 없는 항목: " + k);
            Object v = e.getValue();
            if (Objects.equals(String.valueOf(cur.get(k)), String.valueOf(v))) continue;
            String cast = k.endsWith("_yn") || k.startsWith("prio_") ? "::boolean" : k.matches("night_.*|goal_time|day_from|day_to") ? "::time" : k.equals("holiday_mode") ? "" : "::smallint";
            jdbc.update("UPDATE tb_batch_schedule SET " + k + " = ?" + cast + " WHERE schedule_id = 'MAIN'", String.valueOf(v));
            diff.add(LABEL.get(k) + " " + cur.get(k) + " → " + v);
        }
        if (diff.isEmpty()) throw new IngestException(400, "바뀐 항목이 없습니다.");
        if (ch.containsKey("par_day") || ch.containsKey("par_night")) {
            int d = jdbc.queryForObject("SELECT par_day FROM tb_batch_schedule WHERE schedule_id='MAIN'", Integer.class);
            int n = jdbc.queryForObject("SELECT par_night FROM tb_batch_schedule WHERE schedule_id='MAIN'", Integer.class);
            if (d < 1 || n < 1 || d > 64 || n > 64) throw new IngestException(400, "동시 처리 수는 1~64 입니다.");
        }
        jdbc.update("UPDATE tb_batch_schedule SET updated_at = now(), updated_by = ? WHERE schedule_id = 'MAIN'", user);
        String d = String.join(", ", diff);
        jdbc.update("INSERT INTO tb_batch_schedule_hist (schedule_id, diff, reason, changed_by) VALUES ('MAIN', ?, ?, ?)", d, reason, user);
        audit(user, role, "배치 스케줄 변경", d + " / 사유: " + reason);
        return schedule();
    }

    @PostMapping("/pause")
    public Map<String, Object> pause(@RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role,
                                     @RequestBody Map<String, Object> body) {
        return update(user, role, Map.of("changes", Map.of("active_yn", false), "reason", body.getOrDefault("reason", "")));
    }
    @PostMapping("/resume")
    public Map<String, Object> resume(@RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role,
                                      @RequestBody Map<String, Object> body) {
        return update(user, role, Map.of("changes", Map.of("active_yn", true), "reason", body.getOrDefault("reason", "")));
    }

    /** 수동 실행: 다음 점검 주기에 대기 작업을 시간대와 관계없이 모두 처리 */
    @PostMapping("/run")
    public ResponseEntity<Map<String, Object>> run(@RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role) {
        admin(role);
        scheduler.requestRunNow();
        audit(user, role, "배치 수동 실행", null);
        return ResponseEntity.accepted().body(Map.of("requested", true, "waiting", queue().get("waiting")));
    }

    /** 큐 현황: 상태별 건수 + 최근 작업 */
    @GetMapping("/queue")
    public Map<String, Object> queue() {
        Map<String, Object> o = new LinkedHashMap<>();
        Map<String, Long> cnt = new LinkedHashMap<>();
        for (String s : List.of("RECEIVED", "PROCESSING", "RETRY", "HOLD", "DONE", "FAILED")) cnt.put(s, 0L);
        jdbc.queryForList("SELECT status, COUNT(*) n FROM tb_ingest_job GROUP BY status").forEach(r -> cnt.put((String) r.get("status"), ((Number) r.get("n")).longValue()));
        o.put("counts", cnt);
        o.put("waiting", jdbc.queryForObject("SELECT COUNT(*) FROM tb_ingest_job j JOIN tb_call c ON c.call_id = j.call_id WHERE j.status IN ('RECEIVED','RETRY') AND c.call_type <> 'LIVE'", Long.class));
        o.put("jobs", jdbc.queryForList("SELECT j.job_id, j.call_id, j.channel, j.priority, j.status, j.stage, j.retry_cnt, j.next_run_at, j.err_msg, j.received_at, j.done_at, j.elapsed_ms, c.call_type, c.agent_id, c.score " +
                "FROM tb_ingest_job j JOIN tb_call c ON c.call_id = j.call_id ORDER BY j.received_at DESC LIMIT 100"));
        return o;
    }

    /** 실패 목록(DLQ) 작업 다시 넣기 */
    @PostMapping("/jobs/{jobId}/retry")
    public Map<String, Object> retry(@PathVariable String jobId, @RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role) {
        admin(role);
        int n = jdbc.update("UPDATE tb_ingest_job SET status = 'RETRY', retry_cnt = 0, next_run_at = NULL, err_msg = NULL WHERE job_id = ? AND status IN ('FAILED','HOLD')", jobId);
        if (n == 0) throw new IngestException(409, "실패/보류 상태 작업만 다시 넣을 수 있습니다.");
        audit(user, role, "배치 작업 재처리", jobId);
        return Map.of("jobId", jobId, "status", "RETRY");
    }

    private void admin(String role) { if (!"ADMIN".equalsIgnoreCase(role) && !"SYSADMIN".equalsIgnoreCase(role)) throw new IngestException(403, "시스템 관리자만 변경할 수 있습니다."); }
    private void audit(String user, String role, String action, String target) {
        jdbc.update("INSERT INTO tb_audit_log (user_id, role_cd, action, target) VALUES (?,?,?,?)", user, role, action, target);
    }
}
