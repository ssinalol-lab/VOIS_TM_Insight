package com.powervoice.vois.media;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** 매직 바이트로 포맷 판별 + WAV/MP3 헤더에서 코덱/샘플레이트/채널 읽기 (데모 fxSniff/fxWav와 같은 규칙) */
public final class MediaProbe {
    private MediaProbe() {}

    public static MediaInfo probe(byte[] b, String fileName) {
        String fmt = sniff(b, fileName);
        return switch (fmt) {
            case "wav" -> wav(b);
            case "mp3" -> mp3(b);
            case "m4a" -> new MediaInfo("m4a", "audio/mp4", "aac", null, null, null);
            case "ogg" -> new MediaInfo("ogg", "audio/ogg", null, null, null, null);
            case "flac" -> new MediaInfo("flac", "audio/flac", "flac", null, null, null);
            case "webm" -> new MediaInfo("webm", "audio/webm", null, null, null, null);
            case "amr" -> new MediaInfo("amr", "audio/amr", "amr", 8000, 1, null);
            case "wma" -> new MediaInfo("wma", "audio/x-ms-wma", "wma", null, null, null);
            default -> new MediaInfo("unknown", "application/octet-stream", null, null, null, null);
        };
    }

    static String sniff(byte[] b, String name) {
        if (b.length < 12) return "unknown";
        String h4 = new String(b, 0, 4, java.nio.charset.StandardCharsets.ISO_8859_1);
        if (h4.equals("RIFF") && new String(b, 8, 4, java.nio.charset.StandardCharsets.ISO_8859_1).equals("WAVE")) return "wav";
        if (h4.startsWith("ID3") || ((b[0] & 0xFF) == 0xFF && (b[1] & 0xE0) == 0xE0)) return "mp3";
        if (new String(b, 4, 4, java.nio.charset.StandardCharsets.ISO_8859_1).equals("ftyp")) return "m4a";
        if (h4.equals("OggS")) return "ogg";
        if (h4.equals("fLaC")) return "flac";
        if ((b[0] & 0xFF) == 0x1A && (b[1] & 0xFF) == 0x45 && (b[2] & 0xFF) == 0xDF && (b[3] & 0xFF) == 0xA3) return "webm";
        if (new String(b, 0, 5, java.nio.charset.StandardCharsets.ISO_8859_1).equals("#!AMR")) return "amr";
        if ((b[0] & 0xFF) == 0x30 && (b[1] & 0xFF) == 0x26 && (b[2] & 0xFF) == 0xB2 && (b[3] & 0xFF) == 0x75) return "wma";
        return "unknown";
    }

    static MediaInfo wav(byte[] b) {
        ByteBuffer bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        int p = 12, fmtTag = 0, ch = 0, sr = 0, bits = 0; long dataLen = 0;
        while (p + 8 <= b.length) {
            String id = new String(b, p, 4, java.nio.charset.StandardCharsets.ISO_8859_1);
            long len = Integer.toUnsignedLong(bb.getInt(p + 4));
            if (id.equals("fmt ")) {
                fmtTag = bb.getShort(p + 8) & 0xFFFF; ch = bb.getShort(p + 10); sr = bb.getInt(p + 12); bits = bb.getShort(p + 22);
                if (fmtTag == 0xFFFE && len >= 26) fmtTag = bb.getShort(p + 32) & 0xFFFF; // WAVE_FORMAT_EXTENSIBLE
            } else if (id.equals("data")) { dataLen = Math.min(len, b.length - p - 8L); break; }
            p += 8 + (int) len + (int) (len & 1);
        }
        String codec = switch (fmtTag) { case 1 -> "pcm_s" + bits + "le"; case 3 -> "pcm_f" + bits + "le"; case 6 -> "alaw"; case 7 -> "mulaw"; default -> "fmt_" + fmtTag; };
        Double dur = (sr > 0 && ch > 0 && bits > 0) ? dataLen / (double) (sr * ch * (bits / 8)) : null;
        return new MediaInfo("wav", "audio/wav", codec, sr, ch, dur == null ? null : Math.round(dur * 100) / 100.0);
    }

    private static final int[][] MP3_SR = {{11025, 12000, 8000}, {0, 0, 0}, {22050, 24000, 16000}, {44100, 48000, 32000}};

    static MediaInfo mp3(byte[] b) {
        int p = 0;
        if (b[0] == 'I' && b[1] == 'D' && b[2] == '3') p = 10 + ((b[6] & 0x7F) << 21 | (b[7] & 0x7F) << 14 | (b[8] & 0x7F) << 7 | (b[9] & 0x7F));
        for (; p + 4 < b.length; p++) {
            if ((b[p] & 0xFF) == 0xFF && (b[p + 1] & 0xE0) == 0xE0) {
                int ver = (b[p + 1] >> 3) & 3, sri = (b[p + 2] >> 2) & 3, mode = (b[p + 3] >> 6) & 3;
                if (ver == 1 || sri == 3) continue;
                return new MediaInfo("mp3", "audio/mpeg", "mp3", MP3_SR[ver][sri], mode == 3 ? 1 : 2, null);
            }
        }
        return new MediaInfo("mp3", "audio/mpeg", "mp3", null, null, null);
    }
}
