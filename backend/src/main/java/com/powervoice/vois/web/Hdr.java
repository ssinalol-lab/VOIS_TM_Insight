package com.powervoice.vois.web;

import com.powervoice.vois.ingest.IngestException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;

/** 화면 API 공통: 역할 확인, 감사 로그, 오늘(KST) */
final class Hdr {
    static final ZoneId KST = ZoneId.of("Asia/Seoul");
    static final Set<String> MANAGERS = Set.of("QA", "LEADER", "CENTER", "SYSADMIN");
    private Hdr() {}
    static void need(String role, Set<String> allowed, String msg) { if (!allowed.contains(role)) throw new IngestException(403, msg); }
    static LocalDate today() { return LocalDate.now(KST); }
    static void audit(JdbcTemplate jdbc, String user, String role, String action, String target) {
        jdbc.update("INSERT INTO tb_audit_log (user_id, role_cd, action, target) VALUES (?,?,?,?)", user, role, action, target == null ? null : target.substring(0, Math.min(300, target.length())));
    }
    static String req(Object v, String msg) { String s = v == null ? "" : String.valueOf(v).trim(); if (s.isEmpty()) throw new IngestException(400, msg); return s; }
}
