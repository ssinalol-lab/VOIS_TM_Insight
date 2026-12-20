package com.powervoice.vois.pipeline;

/** 엔진이 설정되지 않아 처리할 수 없음 → 작업을 HOLD로 두고 엔진 연결 후 재개 */
public class HoldException extends RuntimeException {
    public HoldException(String msg) { super(msg); }
}
