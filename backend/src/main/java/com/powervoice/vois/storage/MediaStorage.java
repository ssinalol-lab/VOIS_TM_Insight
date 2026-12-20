package com.powervoice.vois.storage;

/**
 * 녹취 파일 본문 저장소. 메타(tb_media_object)는 IngestService가 쓰고, 본문만 이 인터페이스가 맡는다.
 * DB 저장(DbMediaStorage) → S3(S3MediaStorage) 전환은 vois.storage.type 설정만 바꾸면 된다.
 */
public interface MediaStorage {
    /** tb_media_object.storage_type 에 기록할 값 (DB / S3 / FS) */
    String type();
    /** S3 버킷 (DB 저장이면 null) */
    default String bucket() { return null; }
    void put(java.util.UUID mediaId, String objectKey, byte[] data, String contentType);
    byte[] get(java.util.UUID mediaId, String objectKey);
    void delete(java.util.UUID mediaId, String objectKey);
}
