package com.powervoice.vois.storage;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** 기본 모드: 파일 본문을 tb_media_blob(bytea)에 저장 */
@Component
@ConditionalOnProperty(prefix = "vois.storage", name = "type", havingValue = "db", matchIfMissing = true)
public class DbMediaStorage implements MediaStorage {
    private final JdbcTemplate jdbc;
    public DbMediaStorage(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    @Override public String type() { return "DB"; }
    @Override public void put(UUID mediaId, String objectKey, byte[] data, String contentType) {
        jdbc.update("INSERT INTO tb_media_blob (media_id, data) VALUES (?, ?) ON CONFLICT (media_id) DO UPDATE SET data = EXCLUDED.data", mediaId, data);
    }
    @Override public byte[] get(UUID mediaId, String objectKey) {
        return jdbc.queryForObject("SELECT data FROM tb_media_blob WHERE media_id = ?", byte[].class, mediaId);
    }
    @Override public void delete(UUID mediaId, String objectKey) {
        jdbc.update("DELETE FROM tb_media_blob WHERE media_id = ?", mediaId);
    }
}
