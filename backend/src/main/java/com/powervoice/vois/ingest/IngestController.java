package com.powervoice.vois.ingest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;

/**
 * 연동 GW 녹취 수신 API (설계서 '녹취 배치 수신과 처리')
 *  POST /api/v1/ingest/recordings   multipart: file(녹취), meta(JSON, IngestMeta)   헤더 X-GW-Key
 *  GET  /api/v1/ingest/jobs/{jobId}  수신 큐 작업 상태 + 단계 이력
 *  GET  /api/v1/calls/{callId}/recordings/{role}/content   녹취 재생 (ORIGINAL / NORM_TX / NORM_RX / NORM_MONO)
 */
@RestController
@RequestMapping("/api/v1")
public class IngestController {
    private final IngestService svc;
    private final String gwKey;
    public IngestController(IngestService svc, @Value("${vois.ingest.gw-api-key}") String gwKey) { this.svc = svc; this.gwKey = gwKey; }

    @PostMapping(value = "/ingest/recordings", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<IngestResult> receive(@RequestHeader(value = "X-GW-Key", required = false) String key,
                                                @RequestPart("file") MultipartFile file,
                                                @RequestPart("meta") IngestMeta meta) throws IOException {
        if (key == null || !key.equals(gwKey)) throw new IngestException(401, "연동 키가 올바르지 않습니다.");
        IngestResult r = svc.ingest(file.getBytes(), file.getOriginalFilename(), meta);
        return ResponseEntity.status(r.duplicate() ? 200 : 202).body(r);
    }

    @GetMapping("/ingest/jobs/{jobId}")
    public Map<String, Object> job(@PathVariable String jobId) { return svc.job(jobId); }

    @GetMapping("/calls/{callId}/recordings/{role}/content")
    public ResponseEntity<byte[]> content(@PathVariable String callId, @PathVariable String role) {
        var c = svc.content(callId, role.toUpperCase());
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(c.getKey())).body(c.getValue());
    }

    @ExceptionHandler(IngestException.class)
    public ResponseEntity<Map<String, Object>> err(IngestException e) {
        return ResponseEntity.status(e.status()).body(Map.of("error", e.getMessage(), "status", e.status()));
    }
}
