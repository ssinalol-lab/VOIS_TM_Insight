package com.powervoice.vois.seed;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.powervoice.vois.ingest.IngestMeta;
import com.powervoice.vois.ingest.IngestResult;
import com.powervoice.vois.ingest.IngestService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 목업 녹취(C1~C8 mp3)를 GW 수신과 같은 IngestService 경로로 적재한다.
 * 콜 메타/전사는 Flyway V2__seed.sql 에 있고, 여기서는 녹취 본문만 붙인다. 이미 적재됐으면 건너뛴다.
 */
@Component
@ConditionalOnProperty(prefix = "vois.seed", name = "audio", havingValue = "true", matchIfMissing = true)
public class SeedAudioLoader implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(SeedAudioLoader.class);
    private final IngestService ingest;
    private final JdbcTemplate jdbc;
    private final ObjectMapper om;
    public SeedAudioLoader(IngestService ingest, JdbcTemplate jdbc, ObjectMapper om) { this.ingest = ingest; this.jdbc = jdbc; this.om = om; }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        List<Map<String, String>> list = om.readValue(new ClassPathResource("seed/recordings.json").getInputStream(), new TypeReference<>() {});
        int added = 0;
        for (Map<String, String> s : list) {
            String callId = s.get("callId");
            Integer has = jdbc.queryForObject("SELECT COUNT(*) FROM tb_recording WHERE call_id = ? AND rec_role = 'ORIGINAL'", Integer.class, callId);
            if (has > 0) continue;
            byte[] data = new ClassPathResource("seed/audio/" + s.get("file")).getInputStream().readAllBytes();
            IngestResult r = ingest.ingest(data, s.get("file"), new IngestMeta(callId, s.get("demoKey"), null, null, null, null, null, null, null, "SEED", null));
            log.info("seed audio {} → {} ({}, job {})", s.get("file"), callId, r.media().fmt(), r.jobId());
            added++;
        }
        log.info("seed audio: {} added, {} total", added, list.size());
    }
}
