package com.powervoice.vois.pipeline;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * PVo STT 배치 job API (인터페이스 설계서 3장 배치 STT):
 *  POST {base}/api/v1/stt/jobs  multipart file + options{mode, sample_rate, diarization, tenant_id} → {job_id}
 *  GET  {base}/api/v1/stt/jobs/{id} → {status: queued|running|done|failed, segments:[{start,end,speaker,text}]}
 * 엔진 공식 규격이 확정되면 이 클래스만 맞춘다.
 */
@Component
public class PvoBatchSttClient implements SttClient {
    private final PipelineProperties.Stt cfg;
    private final ObjectMapper om;
    private final JdbcTemplate jdbc;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public PvoBatchSttClient(PipelineProperties p, ObjectMapper om, JdbcTemplate jdbc) { this.cfg = p.stt(); this.om = om; this.jdbc = jdbc; }

    @Override public boolean available() { return "pvo".equalsIgnoreCase(cfg.engine()) && cfg.baseUrl() != null && !cfg.baseUrl().isBlank(); }

    @Override
    public List<Segment> recognize(String callId, byte[] wav, String mode) throws Exception {
        if (!available()) throw new HoldException("STT 엔진이 설정되지 않았습니다 (vois.stt.engine=pvo, base-url)");
        String base = cfg.baseUrl().replaceAll("/+$", "");
        String bd = "----vois" + UUID.randomUUID();
        String opt = om.writeValueAsString(java.util.Map.of("mode", "DIAR".equals(mode) ? "mono" : "channel", "sample_rate", AudioTools.SR,
                "diarization", "DIAR".equals(mode), "tenant_id", cfg.tenantId() == null ? "" : cfg.tenantId()));
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(("--" + bd + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + callId + ".wav\"\r\nContent-Type: audio/wav\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(wav);
        body.write(("\r\n--" + bd + "\r\nContent-Disposition: form-data; name=\"options\"\r\nContent-Type: application/json\r\n\r\n" + opt + "\r\n--" + bd + "--\r\n").getBytes(StandardCharsets.UTF_8));
        long t0 = System.currentTimeMillis();
        HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(base + "/api/v1/stt/jobs")).timeout(Duration.ofSeconds(60))
                .header("Content-Type", "multipart/form-data; boundary=" + bd).POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build(), HttpResponse.BodyHandlers.ofString());
        apiLog(callId, "/api/v1/stt/jobs", r.statusCode(), System.currentTimeMillis() - t0, null);
        if (r.statusCode() >= 300) throw new IllegalStateException("STT 요청 실패 HTTP " + r.statusCode());
        String jobId = om.readTree(r.body()).path("job_id").asText();
        jdbc.update("INSERT INTO tb_stt_job (stt_job_id, call_id, engine, mode, status) VALUES (?,?, 'PVO', ?, 'RUNNING') ON CONFLICT DO NOTHING", jobId, callId, "DIAR".equals(mode) ? "MONO_DIAR" : "STEREO");
        long end = System.currentTimeMillis() + cfg.timeoutSec() * 1000;
        while (System.currentTimeMillis() < end) {
            Thread.sleep(Math.max(200, cfg.pollMs()));
            HttpResponse<String> g = http.send(HttpRequest.newBuilder(URI.create(base + "/api/v1/stt/jobs/" + jobId)).timeout(Duration.ofSeconds(30)).GET().build(), HttpResponse.BodyHandlers.ofString());
            if (g.statusCode() >= 300) continue;
            JsonNode n = om.readTree(g.body());
            String st = n.path("status").asText();
            if ("failed".equals(st)) { jdbc.update("UPDATE tb_stt_job SET status='FAILED', done_at=now(), err_msg=? WHERE stt_job_id=?", n.path("error").asText(""), jobId); throw new IllegalStateException("STT 실패: " + n.path("error").asText("")); }
            if ("done".equals(st)) {
                List<Segment> out = new ArrayList<>();
                for (JsonNode s : n.path("segments")) out.add(new Segment(s.path("start").asDouble(), s.path("end").asDouble(), s.path("speaker").asText(""), s.path("text").asText("")));
                jdbc.update("UPDATE tb_stt_job SET status='DONE', done_at=now() WHERE stt_job_id=?", jobId);
                apiLog(callId, "/api/v1/stt/jobs/{id}", 200, System.currentTimeMillis() - t0, null);
                return out;
            }
        }
        throw new IllegalStateException("STT 시간 초과 (ENGINE_TIMEOUT)");
    }

    private void apiLog(String callId, String ep, int code, long ms, String err) {
        jdbc.update("INSERT INTO tb_api_call_log (target, endpoint, call_id, status_code, elapsed_ms, err_msg) VALUES ('STT',?,?,?,?,?)", ep, callId, code, (int) ms, err);
    }
}
