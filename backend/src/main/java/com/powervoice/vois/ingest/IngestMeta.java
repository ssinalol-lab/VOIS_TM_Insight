package com.powervoice.vois.ingest;

import java.time.OffsetDateTime;

/**
 * 녹취 시스템(연동 GW) → 수신 API 메타 정보. 업로드/시드도 같은 형식을 쓴다.
 * callId 가 없으면 srcCallId 로 콜 ID를 만든다.
 */
public record IngestMeta(
        String callId,          // 콜 ID (없으면 srcCallId 사용)
        String srcCallId,       // 녹취 시스템 원본 콜 ID
        String agentId,         // 상담사 ID
        String prodCd,          // 상품 코드
        String callType,        // SUB 청약 / NONSUB 미청약
        String policyNo,        // 증권/청약 번호
        OffsetDateTime callStartAt,
        Integer custAge,
        String recLayout,       // 녹취 시스템이 알려 준 채널 구성 (STEREO / MONO), 없으면 헤더로 판단
        String channel,         // GW / UPLOAD / SEED / LIVE
        String sha256           // 송신 측 체크섬 (있으면 수신 후 대조)
) {}
