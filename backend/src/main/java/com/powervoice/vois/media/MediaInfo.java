package com.powervoice.vois.media;

/** 입력 판단 1단계 결과: 파일 헤더로 읽은 포맷 정보 (채널 상관도 판정은 정규화 단계에서) */
public record MediaInfo(String fmt, String contentType, String codec, Integer sampleRate, Integer channels, Double durationSec) {}
