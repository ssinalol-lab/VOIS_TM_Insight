package com.powervoice.vois.pipeline;

/** STT 결과 한 발화 (초 단위). speaker: AGENT / CUST / 엔진 라벨(A, B, SPK1 …) */
public record Segment(double start, double end, String speaker, String text) {}
