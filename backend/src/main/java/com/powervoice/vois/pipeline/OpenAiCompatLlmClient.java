package com.powervoice.vois.pipeline;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * 구축형 자체 LLM (vLLM 등 OpenAI 호환 서버, 예: Gemma 4 26B A4B).
 *  POST {url}/v1/chat/completions {model, messages, temperature 0, response_format: json_object}
 * JSON 강제 출력(response_format)은 vLLM 구조화 출력 기능을 쓴다.
 */
public class OpenAiCompatLlmClient implements LlmClient {
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final String url, model, apiKey;
    private final ObjectMapper om;
    public OpenAiCompatLlmClient(String url, String model, String apiKey, ObjectMapper om) {
        this.url = url.replaceAll("/+$", ""); this.model = model; this.apiKey = apiKey; this.om = om;
    }
    @Override public String engine() { return "VLLM"; }
    @Override public String model() { return model; }

    @Override
    public String complete(String callId, String prompt) throws Exception {
        String body = om.writeValueAsString(Map.of("model", model, "temperature", 0, "max_tokens", 8192,
                "messages", List.of(Map.of("role", "user", "content", prompt)),
                "response_format", Map.of("type", "json_object")));
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url + "/v1/chat/completions")).timeout(Duration.ofMinutes(5))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        if (apiKey != null && !apiKey.isBlank()) b.header("Authorization", "Bearer " + apiKey);
        HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() >= 300) throw new IllegalStateException("자체 LLM 호출 실패 HTTP " + r.statusCode() + " " + r.body().substring(0, Math.min(200, r.body().length())));
        JsonNode j = om.readTree(r.body());
        JsonNode ch = j.path("choices").path(0);
        if ("length".equals(ch.path("finish_reason").asText())) throw new IllegalStateException("자체 LLM 응답이 길이 제한으로 잘렸습니다");
        return ch.path("message").path("content").asText();
    }
}
