package com.powervoice.vois.pipeline;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 배치 스케줄러: tb_batch_schedule 설정을 매 점검 주기마다 읽어
 *  - 야간 정기 배치 시간대: 동시 par_night 건씩 계속 처리
 *  - 수시 처리 시간대: micro_every_min 마다 동시 par_day 건 처리
 *  - 일시 정지/휴일 건너뜀, 수동 실행(runNow), 실패 시 재시도/실패 목록(DLQ), 엔진 미설정 HOLD 자동 재개
 * 여러 서버로 늘려도 FOR UPDATE SKIP LOCKED 로 같은 작업을 두 번 잡지 않는다.
 */
@Component
public class BatchScheduler {
    private static final Logger log = LoggerFactory.getLogger(BatchScheduler.class);
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private final JdbcTemplate jdbc;
    private final JobProcessor proc;
    private final SttClient stt;
    private final QaService qa;
    private final AtomicBoolean runNow = new AtomicBoolean(false);
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile Instant lastMicro = Instant.EPOCH;

    public BatchScheduler(JdbcTemplate jdbc, JobProcessor proc, SttClient stt, QaService qa) { this.jdbc = jdbc; this.proc = proc; this.stt = stt; this.qa = qa; }

    public void requestRunNow() { runNow.set(true); }

    @Scheduled(fixedDelayString = "#{${vois.pipeline.poll-seconds:30} * 1000}", initialDelay = 5000)
    public void tick() {
        if (!running.compareAndSet(false, true)) return;
        try {
            resumeHeld();
            Map<String, Object> s = jdbc.queryForMap("SELECT * FROM tb_batch_schedule WHERE schedule_id = 'MAIN'");
            boolean manual = runNow.getAndSet(false);
            if (!Boolean.TRUE.equals(s.get("active_yn")) && !manual) return;
            ZonedDateTime now = ZonedDateTime.now(KST);
            LocalTime t = now.toLocalTime();
            boolean weekend = now.getDayOfWeek() == DayOfWeek.SATURDAY || now.getDayOfWeek() == DayOfWeek.SUNDAY;
            if (!manual && weekend && "SKIP".equals(s.get("holiday_mode"))) return;
            int par;
            if (manual || inWindow(t, lt(s, "night_start"), lt(s, "night_end"))) par = num(s, "par_night");
            else if (inWindow(t, lt(s, "day_from"), lt(s, "day_to")) && Duration.between(lastMicro, Instant.now()).toMinutes() >= num(s, "micro_every_min")) { par = num(s, "par_day"); lastMicro = Instant.now(); }
            else return;
            runBatch(par, Boolean.TRUE.equals(s.get("prio_sub")), Boolean.TRUE.equals(s.get("prio_elder")), num(s, "retry_max"), num(s, "retry_gap_min"), manual);
        } catch (Exception e) {
            log.error("batch tick failed", e);
        } finally { running.set(false); }
    }

    /** 대기 작업을 par 건씩 꺼내 동시에 처리, 대기가 없을 때까지 반복 (수시 처리는 한 번만) */
    void runBatch(int par, boolean pSub, boolean pElder, int retryMax, int gapMin, boolean drain) throws InterruptedException {
        ExecutorService ex = Executors.newFixedThreadPool(Math.max(1, par));
        try {
            do {
                List<String> ids = claim(par, pSub, pElder);
                if (ids.isEmpty()) break;
                List<Future<?>> fs = new ArrayList<>();
                for (String id : ids) fs.add(ex.submit(() -> runOne(id, retryMax, gapMin)));
                for (Future<?> f : fs) { try { f.get(); } catch (ExecutionException ignored) {} }
            } while (drain || isNight());
        } finally { ex.shutdown(); }
    }
    private boolean isNight() {
        Map<String, Object> s = jdbc.queryForMap("SELECT night_start, night_end, active_yn FROM tb_batch_schedule WHERE schedule_id = 'MAIN'");
        return Boolean.TRUE.equals(s.get("active_yn")) && inWindow(ZonedDateTime.now(KST).toLocalTime(), lt(s, "night_start"), lt(s, "night_end"));
    }

    List<String> claim(int n, boolean pSub, boolean pElder) {
        return jdbc.queryForList(
                "UPDATE tb_ingest_job SET status = 'PROCESSING' WHERE job_id IN (" +
                " SELECT j.job_id FROM tb_ingest_job j JOIN tb_call c ON c.call_id = j.call_id" +
                " WHERE j.status IN ('RECEIVED','RETRY') AND (j.next_run_at IS NULL OR j.next_run_at <= now()) AND c.call_type <> 'LIVE'" +
                " ORDER BY CASE WHEN ? AND c.call_type = 'SUB' THEN 1 WHEN ? AND c.elder_yn THEN 2 ELSE 5 END, j.received_at" +
                " LIMIT ? FOR UPDATE OF j SKIP LOCKED) RETURNING job_id", String.class, pSub, pElder, n);
    }

    void runOne(String jobId, int retryMax, int gapMin) {
        try { proc.process(jobId); }
        catch (HoldException h) {
            jdbc.update("UPDATE tb_ingest_job SET status = 'HOLD', err_msg = ? WHERE job_id = ?", h.getMessage(), jobId);
            note(jobId, "warn", "보류: " + h.getMessage());
        } catch (Exception e) {
            String msg = Objects.toString(e.getMessage(), e.getClass().getSimpleName());
            msg = msg.length() > 480 ? msg.substring(0, 480) : msg;
            int n = jdbc.queryForObject("UPDATE tb_ingest_job SET retry_cnt = retry_cnt + 1 WHERE job_id = ? RETURNING retry_cnt", Integer.class, jobId);
            if (n <= retryMax) {
                jdbc.update("UPDATE tb_ingest_job SET status = 'RETRY', err_msg = ?, next_run_at = now() + make_interval(mins => ?) WHERE job_id = ?", msg, gapMin * n, jobId);
                note(jobId, "warn", "재시도 " + n + "/" + retryMax + ": " + msg);
            } else {
                jdbc.update("UPDATE tb_ingest_job SET status = 'FAILED', err_msg = ? WHERE job_id = ?", msg, jobId);
                jdbc.update("UPDATE tb_call SET status = 'FAILED' WHERE call_id = (SELECT call_id FROM tb_ingest_job WHERE job_id = ?)", jobId);
                note(jobId, "err", "실패 목록으로 이동 (재시도 초과): " + msg);
                log.warn("job {} failed: {}", jobId, msg);
            }
        }
    }

    /** 엔진이 연결되면 보류 작업을 다시 큐에 넣는다 */
    void resumeHeld() {
        if (stt.available()) jdbc.update("UPDATE tb_ingest_job SET status = 'RETRY', next_run_at = NULL WHERE status = 'HOLD' AND stage = 'STT'");
        if (qa.available()) jdbc.update("UPDATE tb_ingest_job SET status = 'RETRY', next_run_at = NULL WHERE status = 'HOLD' AND stage = 'QA'");
    }

    private void note(String jobId, String lv, String msg) {
        jdbc.update("INSERT INTO tb_ingest_job_log (job_id, stage, level, msg) SELECT job_id, COALESCE(stage,'-'), ?, ? FROM tb_ingest_job WHERE job_id = ?", lv, msg, jobId);
    }
    static boolean inWindow(LocalTime t, LocalTime a, LocalTime b) { return a.isBefore(b) ? !t.isBefore(a) && t.isBefore(b) : !t.isBefore(a) || t.isBefore(b); }
    private static LocalTime lt(Map<String, Object> s, String k) { return ((java.sql.Time) s.get(k)).toLocalTime(); }
    private static int num(Map<String, Object> s, String k) { return ((Number) s.get(k)).intValue(); }
}
