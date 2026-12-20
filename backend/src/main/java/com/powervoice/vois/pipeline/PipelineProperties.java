package com.powervoice.vois.pipeline;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "vois")
public record PipelineProperties(Pipeline pipeline, Stt stt, Llm llm) {
    public record Pipeline(int pollSeconds, String ffmpeg, String workDir) {}
    public record Stt(String engine, String baseUrl, String tenantId, long pollMs, long timeoutSec) {}
    public record Llm(String engine, String model, String effort, String sllmUrl, String vllmUrl, String vllmModel, String qaSplit, String apiKey) {}
}
