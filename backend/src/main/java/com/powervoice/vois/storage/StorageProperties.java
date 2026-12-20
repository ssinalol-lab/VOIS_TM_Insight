package com.powervoice.vois.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** vois.storage.* : 미디어 저장 위치. type=db(기본) 또는 s3 */
@ConfigurationProperties(prefix = "vois.storage")
public record StorageProperties(String type, String keyPrefix, S3 s3) {
    public record S3(String bucket, String region, String endpoint) {}
    public String prefix() { return keyPrefix == null || keyPrefix.isBlank() ? "calls" : keyPrefix; }
}
