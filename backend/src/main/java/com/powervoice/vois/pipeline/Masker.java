package com.powervoice.vois.pipeline;

import java.util.regex.Pattern;

/** 전사 개인정보 마스킹 (저장 전). 주민/외국인번호, 카드, 계좌, 전화, 이메일 → ● */
public final class Masker {
    private Masker() {}
    private static final Pattern[] P = {
            Pattern.compile("\\d{6}\\s?-?\\s?[1-8]\\d{6}"),
            Pattern.compile("\\d{4}[\\s-]?\\d{4}[\\s-]?\\d{4}[\\s-]?\\d{3,4}"),
            Pattern.compile("01[016789][\\s-]?\\d{3,4}[\\s-]?\\d{4}"),
            Pattern.compile("0\\d{1,2}[\\s-]\\d{3,4}[\\s-]\\d{4}"),
            Pattern.compile("\\d{2,6}-\\d{2,6}-\\d{2,8}"),
            Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.]+")};
    public static String mask(String s) {
        if (s == null) return "";
        String o = s;
        for (Pattern p : P) o = p.matcher(o).replaceAll(m -> "●".repeat(Math.min(m.group().length(), 8)));
        return o;
    }
}
