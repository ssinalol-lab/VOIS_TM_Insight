package com.powervoice.vois.pipeline;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/**
 * 내부 sLLM 게이트웨이 (구축 시 사내망 배포). 규격(안):
 *  POST {url}/v1/generate {"model","prompt","max_tokens","format":"json"} → {"text": "..."}
 * 실제 엔진 규격이 정해지면 이 클래스만 맞춘다.
 */
public class SllmLlmClient implements LlmClient {
    private final String url, model;
    private final ObjectMapper om;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    public SllmLlmClient(String url, String model, ObjectMapper om) { this.url = url.replaceAll("/+$", ""); this.model = model; this.om = om; }
    @Override public String engine() { return "SLLM"; }
    @Override public String model() { return model; }
    @Override
    public String complete(String callId, String prompt) throws Exception {
        String body = om.writeValueAsString(Map.of("model", model, "prompt", prompt, "max_tokens", 16000, "format", "json"));
        HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(url + "/v1/generate")).timeout(Duration.ofMinutes(5))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() >= 300) throw new IllegalStateException("sLLM 호출 실패 HTTP " + r.statusCode());
        return om.readTree(r.body()).path("text").asText();
    }
}
