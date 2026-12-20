package com.powervoice.vois.pipeline;

/** LLM 연동 어댑터. 엔진(Claude / 내부 sLLM)이 바뀌어도 프롬프트와 결과 형식은 같다. */
public interface LlmClient {
    String engine();
    String model();
    /** 프롬프트를 보내고 모델이 쓴 텍스트(JSON 기대)를 돌려준다 */
    String complete(String callId, String prompt) throws Exception;
}
