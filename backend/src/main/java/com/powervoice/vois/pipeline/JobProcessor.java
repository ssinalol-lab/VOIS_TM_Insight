package com.powervoice.vois.pipeline;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.powervoice.vois.ingest.IngestService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 수신 큐 작업 1건 처리: 입력 판단/정규화 → STT → 화자 정리/마스킹 → AI QA → 저장.
 * 이미 끝난 단계(정규화 녹취, 전사)가 있으면 건너뛰므로 재시도/HOLD 재개 시 처음부터 다시 하지 않는다.
 */
@Service
public class JobProcessor {
    private final JdbcTemplate jdbc;
    private final IngestService ingest;
    private final AudioTools audio;
    private final SttClient stt;
    private final QaService qa;
    private final ObjectMapper om;

    public JobProcessor(JdbcTemplate jdbc, IngestService ingest, AudioTools audio, SttClient stt, QaService qa, ObjectMapper om) {
        this.jdbc = jdbc; this.ingest = ingest; this.audio = audio; this.stt = stt; this.qa = qa; this.om = om;
    }

    public void process(String jobId) throws Exception {
        long t0 = System.currentTimeMillis();
        String callId = jdbc.queryForObject("SELECT call_id FROM tb_ingest_job WHERE job_id = ?", String.class, jobId);

        // 1) 입력 판단 + 정규화
        stage(jobId, "NORMALIZE");
        int norm = jdbc.queryForObject("SELECT COUNT(*) FROM tb_recording WHERE call_id = ? AND rec_role LIKE 'NORM_%'", Integer.class, callId);
        String layout;
        if (norm == 0) {
            byte[] src = ingest.content(callId, "ORIGINAL").getValue();
            AudioTools.Normalized n = audio.normalize(src, 0);
            AudioTools.Judge j = n.judge();
            layout = j.layout();
            if ("STEREO".equals(layout)) {
                ingest.storeDerived(callId, "NORM_TX", n.wavs().get(0), j.durationSec());
                ingest.storeDerived(callId, "NORM_RX", n.wavs().get(1), j.durationSec());
            } else ingest.storeDerived(callId, "NORM_MONO", n.wavs().get(0), j.durationSec());
            jdbc.update("UPDATE tb_recording SET judge = ?::jsonb WHERE call_id = ? AND rec_role = 'ORIGINAL'", om.writeValueAsString(j), callId);
            jdbc.update("UPDATE tb_call SET rec_layout = ?, dur_sec = COALESCE(dur_sec, ?), status = 'STT', updated_at = now() WHERE call_id = ?", layout, Math.round(j.durationSec() * 100) / 100.0, callId);
            ingest.log(jobId, "JUDGE", "ok", j.reason() + String.format(" (발화 비율 L %.0f%% / R %.0f%%)", j.actL() * 100, j.actR() * 100), true);
            ingest.log(jobId, "NORMALIZE", "ok", "8kHz/16-bit 변환, " + ("STEREO".equals(layout) ? "상담사(TX)/고객(RX) 분리 저장" : "모노 저장"), true);
        } else {
            layout = jdbc.queryForObject("SELECT rec_layout FROM tb_call WHERE call_id = ?", String.class, callId);
            ingest.log(jobId, "NORMALIZE", "ok", "정규화 녹취 있음, 건너뜀", true);
        }

        // 2) STT + 3) 화자 정리/마스킹
        int utt = jdbc.queryForObject("SELECT COUNT(*) FROM tb_utterance WHERE call_id = ?", Integer.class, callId);
        if (utt == 0) {
            stage(jobId, "STT");
            List<Segment> segs = new ArrayList<>();
            if ("STEREO".equals(layout)) {
                for (Segment s : stt.recognize(callId, ingest.content(callId, "NORM_TX").getValue(), "CHANNEL")) segs.add(new Segment(s.start(), s.end(), "AGENT", s.text()));
                for (Segment s : stt.recognize(callId, ingest.content(callId, "NORM_RX").getValue(), "CHANNEL")) segs.add(new Segment(s.start(), s.end(), "CUST", s.text()));
            } else segs.addAll(roles(stt.recognize(callId, ingest.content(callId, "NORM_MONO").getValue(), "DIAR")));
            segs.sort(Comparator.comparingDouble(Segment::start));
            ingest.log(jobId, "STT", "ok", "발화 " + segs.size() + "개 (" + ("STEREO".equals(layout) ? "채널별 인식" : "모노 화자 분리") + ")", true);
            stage(jobId, "MASK");
            int seq = 0;
            for (Segment s : segs) {
                String t = Masker.mask(s.text()).trim(); if (t.isEmpty()) continue;
                jdbc.update("INSERT INTO tb_utterance (call_id, seq, speaker, start_ms, end_ms, text_masked, syl_rate) VALUES (?,?,?,?,?,?,?)",
                        callId, seq++, s.speaker(), (int) Math.round(s.start() * 1000), (int) Math.round(s.end() * 1000), t, rate(t, s.start(), s.end()));
            }
            ingest.log(jobId, "MASK", "ok", "개인정보 마스킹 후 전사 " + seq + "문장 저장", true);
        } else {
            jdbc.update("UPDATE tb_utterance u SET syl_rate = sub.r FROM (SELECT call_id, seq, CASE WHEN end_ms > start_ms AND length(regexp_replace(text_masked, '[^가-힣0-9]', '', 'g')) >= 12 " +
                    "THEN ROUND(length(regexp_replace(text_masked, '[^가-힣0-9]', '', 'g')) / ((end_ms - start_ms) / 1000.0), 2) END r FROM tb_utterance WHERE call_id = ?) sub " +
                    "WHERE u.call_id = sub.call_id AND u.seq = sub.seq AND u.syl_rate IS NULL", callId);
            ingest.log(jobId, "STT", "ok", "기존 전사 " + utt + "문장 사용, STT 건너뜀", true);
        }

        // 4) AI QA + 5) 저장
        stage(jobId, "QA");
        double score = qa.evaluate(callId);
        ingest.log(jobId, "QA", "ok", "AI 평가 완료 " + score + "점", true);
        jdbc.update("UPDATE tb_ingest_job SET status = 'DONE', stage = 'SAVE', done_at = now(), elapsed_ms = ?, err_msg = NULL WHERE job_id = ?", (int) (System.currentTimeMillis() - t0), jobId);
        ingest.log(jobId, "SAVE", "ok", "저장 완료, 검증 대기로 이동", true);
    }

    /** 모노 화자 분리 결과의 엔진 라벨 → 상담사/고객. 'AIG/상담사/안내' 를 먼저 말한 화자를 상담사로 본다 */
    static List<Segment> roles(List<Segment> in) {
        String agent = null;
        for (Segment s : in) if (s.text() != null && s.text().matches(".*(AIG|상담사|안내|손해보험).*")) { agent = s.speaker(); break; }
        if (agent == null && !in.isEmpty()) agent = in.get(0).speaker();
        List<Segment> o = new ArrayList<>();
        for (Segment s : in) o.add(new Segment(s.start(), s.end(), Objects.equals(s.speaker(), agent) ? "AGENT" : "CUST", s.text()));
        return o;
    }
    static Double rate(String t, double a, double b) {
        long n = t.chars().filter(c -> (c >= 0xAC00 && c <= 0xD7A3) || Character.isDigit(c)).count();
        return b > a && n >= 12 ? Math.round(n / (b - a) * 100) / 100.0 : null;
    }
    private void stage(String jobId, String st) { jdbc.update("UPDATE tb_ingest_job SET stage = ? WHERE job_id = ?", st, jobId); }
}
