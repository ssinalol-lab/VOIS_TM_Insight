package com.powervoice.vois.web;

import com.powervoice.vois.ingest.IngestException;
import com.powervoice.vois.pipeline.LlmCompareService;
import com.powervoice.vois.pipeline.PipelineProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/** LLM 엔진 설정 조회 + 엔진 비교 (QA/시스템 관리자) */
@RestController
@RequestMapping("/api/v1/llm")
public class LlmController {
    private final JdbcTemplate jdbc;
    private final LlmCompareService cmp;
    private final PipelineProperties props;
    public LlmController(JdbcTemplate jdbc, LlmCompareService cmp, PipelineProperties props) { this.jdbc = jdbc; this.cmp = cmp; this.props = props; }

    @GetMapping("/engines")
    public Map<String, Object> engines() {
        return Map.of("engines", cmp.engines(), "active", Objects.toString(props.llm().engine(), "none"), "qaSplit", Objects.toString(props.llm().qaSplit(), "none"),
                "candidates", jdbc.queryForList("SELECT c.call_id, c.data_src, c.call_type, (r.call_id IS NOT NULL) confirmed FROM tb_call c JOIN tb_ai_eval e ON e.call_id = c.call_id LEFT JOIN tb_qa_review r ON r.call_id = c.call_id ORDER BY c.call_id"));
    }

    @PostMapping("/compare")
    public Map<String, Object> compare(@RequestHeader(value = "X-User", defaultValue = "") String user, @RequestHeader(value = "X-Role", defaultValue = "") String role, @RequestBody Map<String, Object> b) {
        Hdr.need(role, Set.of("QA", "SYSADMIN"), "QA/시스템 관리자만 실행합니다.");
        @SuppressWarnings("unchecked") List<String> ids = (List<String>) b.getOrDefault("callIds", List.of());
        if (ids.isEmpty() || ids.size() > 50) throw new IngestException(400, "콜을 1~50건 고르세요.");
        try {
            String id = cmp.start(ids, String.valueOf(b.get("a")), String.valueOf(b.get("b")), Boolean.TRUE.equals(b.get("splitA")), Boolean.TRUE.equals(b.get("splitB")), user);
            Hdr.audit(jdbc, user, role, "LLM 엔진 비교", id + " " + b.get("a") + " vs " + b.get("b") + " " + ids.size() + "건");
            return Map.of("runId", id);
        } catch (IllegalArgumentException e) { throw new IngestException(400, e.getMessage()); }
    }

    @GetMapping("/compare")
    public List<Map<String, Object>> runs() {
        return jdbc.queryForList("SELECT run_id, engine_a, engine_b, split_a, split_b, array_length(call_ids,1) n, status, summary::text summary, created_by, created_at, done_at FROM tb_llm_compare ORDER BY created_at DESC LIMIT 30");
    }

    @GetMapping("/compare/{id}")
    public Map<String, Object> run(@PathVariable String id) {
        return jdbc.queryForMap("SELECT run_id, engine_a, engine_b, split_a, split_b, status, summary::text summary, detail::text detail, created_at, done_at FROM tb_llm_compare WHERE run_id = ?", id);
    }
}
