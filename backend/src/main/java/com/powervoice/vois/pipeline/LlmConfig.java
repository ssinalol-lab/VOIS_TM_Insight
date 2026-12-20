package com.powervoice.vois.pipeline;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class LlmConfig {
    /** vois.llm.engine = claude | sllm | none. none이면 null을 돌려 QA 단계가 HOLD로 대기 */
    @Bean
    public LlmRouter llmRouter(PipelineProperties p, ObjectMapper om) {
        String e = p.llm().engine() == null ? "none" : p.llm().engine().toLowerCase();
        LlmClient c = switch (e) {
            case "claude" -> new ClaudeLlmClient(p.llm().model(), p.llm().effort());
            case "sllm" -> new SllmLlmClient(p.llm().sllmUrl(), p.llm().model(), om);
            default -> null;
        };
        return new LlmRouter(c);
    }
    public record LlmRouter(LlmClient client) {}
}
