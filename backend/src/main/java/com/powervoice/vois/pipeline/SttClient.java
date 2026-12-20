package com.powervoice.vois.pipeline;

import java.util.List;

public interface SttClient {
    /** mode: CHANNEL(한 화자 채널) / DIAR(모노 화자 분리) */
    List<Segment> recognize(String callId, byte[] wav, String mode) throws Exception;
    boolean available();
}
