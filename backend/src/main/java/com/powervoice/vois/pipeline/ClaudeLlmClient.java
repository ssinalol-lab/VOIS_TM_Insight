package com.powervoice.vois.pipeline;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.MessageCreateParams;

import java.util.Optional;

/**
 * Claude API (공식 Java SDK). 인증은 ANTHROPIC_API_KEY 환경 변수.
 * 거절(refusal) 시 서버 측 자동 대체 모델(fallbacks: default)을 켜 둔다.
 */
public class ClaudeLlmClient implements LlmClient {
    private final AnthropicClient client = AnthropicOkHttpClient.fromEnv();
    private final String model;
    private final BetaOutputConfig.Effort effort;

    public ClaudeLlmClient(String model, String effort) {
        this.model = model;
        this.effort = switch (effort == null ? "medium" : effort.toLowerCase()) {
            case "low" -> BetaOutputConfig.Effort.LOW;
            case "high" -> BetaOutputConfig.Effort.HIGH;
            case "xhigh" -> BetaOutputConfig.Effort.XHIGH;
            case "max" -> BetaOutputConfig.Effort.MAX;
            default -> BetaOutputConfig.Effort.MEDIUM;
        };
    }
    @Override public String engine() { return "CLAUDE"; }
    @Override public String model() { return model; }

    @Override
    public String complete(String callId, String prompt) {
        MessageCreateParams params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(16000L)
                .outputConfig(BetaOutputConfig.builder().effort(effort).build())
                .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
                .fallbacksDefault()
                .addUserMessage(prompt)
                .build();
        BetaMessage res = client.beta().messages().create(params);
        if (res.stopReason().equals(Optional.of(BetaStopReason.REFUSAL)))
            throw new IllegalStateException("모델이 요청을 거절했습니다 (refusal)");
        StringBuilder sb = new StringBuilder();
        res.content().forEach(b -> b.text().ifPresent(t -> sb.append(t.text())));
        return sb.toString();
    }
}
