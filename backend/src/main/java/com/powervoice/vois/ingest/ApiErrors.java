package com.powervoice.vois.ingest;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/** 모든 API 공통 오류 응답 {error, status} */
@RestControllerAdvice
public class ApiErrors {
    @ExceptionHandler(IngestException.class)
    public ResponseEntity<Map<String, Object>> err(IngestException e) {
        return ResponseEntity.status(e.status()).body(Map.of("error", e.getMessage(), "status", e.status()));
    }
}
