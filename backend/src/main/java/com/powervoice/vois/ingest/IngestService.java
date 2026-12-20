package com.powervoice.vois.ingest;

import com.powervoice.vois.media.MediaInfo;
import com.powervoice.vois.media.MediaProbe;
import com.powervoice.vois.storage.MediaStorage;
import com.powervoice.vois.storage.StorageProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 녹취 수신 공통 경로: GW 연동, 화면 업로드, 시드 적재가 모두 이 메서드로 들어온다.
 * 1) 체크섬 검증/중복 판정 2) 헤더로 포맷 판별 3) 저장소에 본문 저장 4) 콜/녹취/수신 큐 작업 기록.
 * 이후 정규화 → STT → 마스킹 → AI QA 는 스케줄러가 tb_ingest_job 을 꺼내 처리한다.
 */
@Service
public class IngestService {
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private final JdbcTemplate jdbc;
    private final MediaStorage storage;
    private final StorageProperties props;

    public IngestService(JdbcTemplate jdbc, MediaStorage storage, StorageProperties props) {
        this.jdbc = jdbc; this.storage = storage; this.props = props;
    }

    @Transactional
    public IngestResult ingest(byte[] data, String fileName, IngestMeta m) {
        if (data == null || data.length == 0) throw new IngestException(400, "빈 파일입니다.");
        String sha = sha256(data);
        if (m.sha256() != null && !m.sha256().isBlank() && !m.sha256().equalsIgnoreCase(sha))
            throw new IngestException(422, "체크섬이 맞지 않습니다. 재전송이 필요합니다.");

        // 같은 파일이 이미 들어왔으면 기존 작업을 돌려준다 (GW 재전송 대비, 멱등)
        List<Map<String, Object>> dup = jdbc.queryForList(
                "SELECT j.job_id, r.call_id, o.media_id, j.status, j.priority FROM tb_media_object o " +
                "JOIN tb_recording r ON r.media_id = o.media_id AND r.rec_role = 'ORIGINAL' " +
                "LEFT JOIN tb_ingest_job j ON j.call_id = r.call_id WHERE o.sha256 = ? ORDER BY j.received_at LIMIT 1", sha);
        MediaInfo info = MediaProbe.probe(data, fileName);
        if (!dup.isEmpty()) {
            Map<String, Object> d = dup.get(0);
            return new IngestResult((String) d.get("job_id"), (String) d.get("call_id"), (UUID) d.get("media_id"),
                    (String) d.get("status"), d.get("priority") == null ? 5 : ((Number) d.get("priority")).intValue(), true, info);
        }
        if ("unknown".equals(info.fmt())) throw new IngestException(415, "지원하지 않는 오디오 형식입니다.");

        String callId = firstNonBlank(m.callId(), m.srcCallId());
        if (callId == null) throw new IngestException(400, "callId 또는 srcCallId 가 필요합니다.");
        String channel = firstNonBlank(m.channel(), "GW");
        String layout = firstNonBlank(m.recLayout(), info.channels() == null ? null : (info.channels() >= 2 ? "STEREO" : "MONO"));

        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM tb_call WHERE call_id = ?", Integer.class, callId);
        if (exists == 0) {
            if (m.agentId() == null) throw new IngestException(400, "새 콜은 agentId 가 필요합니다.");
            OffsetDateTime start = m.callStartAt() != null ? m.callStartAt() : OffsetDateTime.now(KST);
            jdbc.update("INSERT INTO tb_call (call_id, src_call_id, data_src, agent_id, prod_cd, call_type, policy_no, call_start_at, dur_sec, cust_age, elder_yn, rec_layout, status) " +
                            "VALUES (?,?,?,?,?,?,?,?,?,?,?,?, 'RECEIVED')",
                    callId, m.srcCallId(), channel, m.agentId(), m.prodCd(), firstNonBlank(m.callType(), "SUB"), m.policyNo(), start,
                    info.durationSec(), m.custAge(), m.custAge() != null && m.custAge() >= 65, layout);
        } else {
            jdbc.update("UPDATE tb_call SET rec_layout = COALESCE(rec_layout, ?), dur_sec = COALESCE(dur_sec, ?), updated_at = now() WHERE call_id = ?",
                    layout, info.durationSec(), callId);
        }

        Map<String, Object> call = jdbc.queryForMap("SELECT call_type, elder_yn, call_start_at FROM tb_call WHERE call_id = ?", callId);
        UUID mediaId = UUID.randomUUID();
        OffsetDateTime at = ((java.sql.Timestamp) call.get("call_start_at")).toInstant().atZone(KST).toOffsetDateTime();
        String key = String.format("%s/%s/%s/original.%s", props.prefix(), at.format(DateTimeFormatter.ofPattern("yyyy/MM/dd")), callId, info.fmt());

        jdbc.update("INSERT INTO tb_media_object (media_id, storage_type, bucket, object_key, content_type, byte_size, sha256, fmt, codec, sample_rate, channels, duration_sec) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                mediaId, storage.type(), storage.bucket(), key, info.contentType(), (long) data.length, sha, info.fmt(), info.codec(), info.sampleRate(), info.channels(), info.durationSec());
        storage.put(mediaId, key, data, info.contentType()); // 메타 먼저 기록 후 본문 저장 (DB 모드는 FK, S3 모드는 실패 시 트랜잭션 롤백)
        jdbc.update("INSERT INTO tb_recording (call_id, media_id, rec_role, judge) VALUES (?, ?, 'ORIGINAL', ?::jsonb)",
                callId, mediaId, "{\"header_channels\":" + info.channels() + ",\"declared\":\"" + (m.recLayout() == null ? "" : m.recLayout()) + "\"}");

        int priority = "SUB".equals(call.get("call_type")) ? 1 : Boolean.TRUE.equals(call.get("elder_yn")) ? 2 : 5;
        if ("SUB".equals(call.get("call_type")) && Boolean.TRUE.equals(call.get("elder_yn"))) priority = 1;
        String jobId = "J-" + UUID.randomUUID().toString().substring(0, 12);
        jdbc.update("INSERT INTO tb_ingest_job (job_id, call_id, channel, priority, status, stage) VALUES (?,?,?,?, 'RECEIVED', 'JUDGE')", jobId, callId, channel, priority);
        log(jobId, "RECEIVE", "ok", String.format("%s 수신 %s, %d bytes, %s %sHz %sch", channel, info.fmt(), data.length, info.codec(), info.sampleRate(), info.channels()));
        log(jobId, "STORE", "ok", storage.type() + " " + key);
        return new IngestResult(jobId, callId, mediaId, "RECEIVED", priority, false, info);
    }

    /** 정규화 결과 등 파생 녹취 저장 (원본과 같은 저장소/키 규칙, 역할만 다름) */
    @Transactional
    public UUID storeDerived(String callId, String role, byte[] wav, Double durationSec) {
        Map<String, Object> call = jdbc.queryForMap("SELECT call_start_at FROM tb_call WHERE call_id = ?", callId);
        OffsetDateTime at = ((java.sql.Timestamp) call.get("call_start_at")).toInstant().atZone(KST).toOffsetDateTime();
        String key = String.format("%s/%s/%s/%s.wav", props.prefix(), at.format(DateTimeFormatter.ofPattern("yyyy/MM/dd")), callId, role.toLowerCase());
        for (Map<String, Object> old : jdbc.queryForList("SELECT o.media_id, o.object_key FROM tb_recording r JOIN tb_media_object o ON o.media_id = r.media_id WHERE r.call_id = ? AND r.rec_role = ?", callId, role)) {
            jdbc.update("DELETE FROM tb_recording WHERE call_id = ? AND rec_role = ?", callId, role);
            storage.delete((UUID) old.get("media_id"), (String) old.get("object_key"));
            jdbc.update("DELETE FROM tb_media_object WHERE media_id = ?", old.get("media_id"));
        }
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO tb_media_object (media_id, storage_type, bucket, object_key, content_type, byte_size, sha256, fmt, codec, sample_rate, channels, duration_sec) VALUES (?,?,?,?, 'audio/wav', ?, ?, 'wav', 'pcm_s16le', 8000, 1, ?)",
                id, storage.type(), storage.bucket(), key, (long) wav.length, sha256(wav), durationSec);
        storage.put(id, key, wav, "audio/wav");
        jdbc.update("INSERT INTO tb_recording (call_id, media_id, rec_role) VALUES (?,?,?)", callId, id, role);
        return id;
    }

    public void log(String jobId, String stage, String level, String msg, boolean pub) { log(jobId, stage, level, msg); }

    public Map<String, Object> job(String jobId) {
        List<Map<String, Object>> j = jdbc.queryForList("SELECT * FROM tb_ingest_job WHERE job_id = ?", jobId);
        if (j.isEmpty()) throw new IngestException(404, "작업이 없습니다.");
        Map<String, Object> r = new java.util.LinkedHashMap<>(j.get(0));
        r.put("logs", jdbc.queryForList("SELECT stage, level, msg, at FROM tb_ingest_job_log WHERE job_id = ? ORDER BY log_id", jobId));
        return r;
    }

    /** 재생/STT용 본문 조회 (저장소 종류와 무관) */
    public Map.Entry<String, byte[]> content(String callId, String role) {
        List<Map<String, Object>> r = jdbc.queryForList("SELECT o.media_id, o.object_key, o.content_type FROM tb_recording r JOIN tb_media_object o ON o.media_id = r.media_id WHERE r.call_id = ? AND r.rec_role = ?", callId, role);
        if (r.isEmpty()) throw new IngestException(404, "녹취가 없습니다.");
        Map<String, Object> x = r.get(0);
        return Map.entry((String) x.get("content_type"), storage.get((UUID) x.get("media_id"), (String) x.get("object_key")));
    }

    private void log(String jobId, String stage, String level, String msg) {
        jdbc.update("INSERT INTO tb_ingest_job_log (job_id, stage, level, msg) VALUES (?,?,?,?)", jobId, stage, level, msg);
    }
    static String sha256(byte[] d) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(d)); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
    private static String firstNonBlank(String... v) { for (String s : v) if (s != null && !s.isBlank()) return s; return null; }
}
