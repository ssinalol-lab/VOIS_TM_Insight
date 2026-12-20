package com.powervoice.vois.pipeline;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.LinkedHashMap;
import java.util.Map;

@Configuration
public class LlmConfig {
    /** vois.llm.engine = claude | vllm | sllm | none. none이면 null을 돌려 QA 단계가 HOLD로 대기 */
    @Bean
    public LlmRouter llmRouter(LlmRegistry reg, PipelineProperties p) {
        String e = p.llm() == null || p.llm().engine() == null ? "none" : p.llm().engine().toLowerCase();
        return new LlmRouter(reg.get(e));
    }

    /** 설정된 엔진 전부 (엔진 비교용). claude는 ANTHROPIC_API_KEY가 있을 때, vllm/sllm은 주소가 있을 때 */
    @Bean
    public LlmRegistry llmRegistry(PipelineProperties p, ObjectMapper om) {
        Map<String, LlmClient> m = new LinkedHashMap<>();
        var l = p.llm();
        String claudeModel = l.model() != null && l.model().startsWith("claude") ? l.model() : "claude-opus-5-5";
        if ("claude".equalsIgnoreCase(l.engine()) || (System.getenv("ANTHROPIC_API_KEY") != null && !System.getenv("ANTHROPIC_API_KEY").isBlank())) m.put("claude", new ClaudeLlmClient(claudeModel, l.effort()));
        if (l.vllmUrl() != null && !l.vllmUrl().isBlank()) m.put("vllm", new OpenAiCompatLlmClient(l.vllmUrl(), l.vllmModel() == null ? "google/gemma-4-26B-A4B-it" : l.vllmModel(), l.apiKey(), om));
        if (l.sllmUrl() != null && !l.sllmUrl().isBlank()) m.put("sllm", new SllmLlmClient(l.sllmUrl(), l.model(), om));
        return new LlmRegistry(m);
    }

    public record LlmRouter(LlmClient client) {}
    public record LlmRegistry(Map<String, LlmClient> clients) { public LlmClient get(String k) { return clients.get(k); } }
}
