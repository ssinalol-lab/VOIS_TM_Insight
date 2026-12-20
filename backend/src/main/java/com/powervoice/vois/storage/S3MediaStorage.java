package com.powervoice.vois.storage;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;

import java.net.URI;
import java.util.UUID;

/** S3 / S3 호환(MinIO 등) 모드. 인증은 AWS 기본 자격 증명 체인(환경 변수, IAM 역할)을 쓴다. */
@Component
@ConditionalOnProperty(prefix = "vois.storage", name = "type", havingValue = "s3")
public class S3MediaStorage implements MediaStorage {
    private final S3Client s3;
    private final String bucket;
    public S3MediaStorage(StorageProperties p) {
        S3ClientBuilder b = S3Client.builder().region(Region.of(p.s3().region()));
        if (p.s3().endpoint() != null && !p.s3().endpoint().isBlank()) b = b.endpointOverride(URI.create(p.s3().endpoint())).forcePathStyle(true);
        this.s3 = b.build();
        this.bucket = p.s3().bucket();
    }
    @Override public String type() { return "S3"; }
    @Override public String bucket() { return bucket; }
    @Override public void put(UUID mediaId, String key, byte[] data, String contentType) {
        s3.putObject(r -> r.bucket(bucket).key(key).contentType(contentType).serverSideEncryption("AES256"), RequestBody.fromBytes(data));
    }
    @Override public byte[] get(UUID mediaId, String key) {
        return s3.getObjectAsBytes(r -> r.bucket(bucket).key(key)).asByteArray();
    }
    @Override public void delete(UUID mediaId, String key) { s3.deleteObject(r -> r.bucket(bucket).key(key)); }
}
