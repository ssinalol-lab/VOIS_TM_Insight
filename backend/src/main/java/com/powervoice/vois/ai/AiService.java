package com.powervoice.vois.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.powervoice.vois.ingest.IngestException;
import com.powervoice.vois.pipeline.LlmConfig;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** 코칭/AI Tutor/보장분석/실시간 추천 등 화면용 LLM 호출 공통 (엔진은 QA와 같은 어댑터: Claude / 내부 sLLM) */
@Service
public class AiService {
    private final LlmConfig.LlmRouter llm;
    private final ObjectMapper om;
    private final JdbcTemplate jdbc;
    public AiService(LlmConfig.LlmRouter llm, ObjectMapper om, JdbcTemplate jdbc) { this.llm = llm; this.om = om; this.jdbc = jdbc; }

    public boolean available() { return llm.client() != null; }

    /** prompt → JSON 하나. 엔진 미설정이면 503 */
    public JsonNode json(String purpose, String ref, String prompt) {
        if (llm.client() == null) throw new IngestException(503, "AI 엔진이 연결되지 않았습니다 (vois.llm.engine=claude|sllm).");
        long t0 = System.currentTimeMillis();
        try {
            String t = llm.client().complete(ref, prompt + "\n\n[출력] 다른 글 없이 JSON 하나만.");
            log(purpose, ref, 200, System.currentTimeMillis() - t0, null);
            int a = t.indexOf('{'), b = t.lastIndexOf('}');
            if (a < 0 || b <= a) throw new IllegalStateException("AI 응답에서 JSON을 찾지 못했습니다");
            return om.readTree(t.substring(a, b + 1));
        } catch (IngestException e) { throw e; }
        catch (Exception e) {
            log(purpose, ref, 500, System.currentTimeMillis() - t0, e.getMessage());
            throw new IngestException(502, "AI 호출 실패: " + e.getMessage());
        }
    }
    public String engine() { return llm.client() == null ? null : llm.client().engine() + " " + llm.client().model(); }

    private void log(String purpose, String ref, int code, long ms, String err) {
        jdbc.update("INSERT INTO tb_api_call_log (target, endpoint, call_id, status_code, elapsed_ms, err_msg) VALUES ('LLM',?,?,?,?,?)",
                purpose + " " + engine(), ref != null && ref.length() <= 40 && jdbc.queryForObject("SELECT COUNT(*) FROM tb_call WHERE call_id = ?", Integer.class, ref) > 0 ? ref : null,
                code, (int) ms, err == null ? null : err.substring(0, Math.min(500, err.length())));
    }
}
