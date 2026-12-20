package com.powervoice.vois.pipeline;

import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 입력 판단 + 정규화. ffmpeg로 모든 포맷을 8kHz/16-bit PCM으로 풀고,
 * 2채널이면 20ms 에너지 VAD로 채널별 발화량, 좌우 상관도를 계산해 스테레오/모노를 정한다 (데모 fxJudge와 같은 규칙).
 */
@Component
public class AudioTools {
    public static final int SR = 8000;
    private final PipelineProperties props;
    public AudioTools(PipelineProperties props) { this.props = props; }

    public record Judge(String layout, int channels, double corr, double actL, double actR, Integer soloChannel, String reason, double durationSec) {}
    public record Normalized(Judge judge, List<byte[]> wavs) {} // STEREO: [TX(상담사), RX(고객)], MONO: [mono]

    /** agentChannel: 스테레오일 때 상담사 채널 (0=왼쪽, 1=오른쪽) */
    public Normalized normalize(byte[] src, int agentChannel) throws IOException, InterruptedException {
        Path dir = Files.createDirectories(Path.of(props.pipeline().workDir()));
        Path in = Files.createTempFile(dir, "in-", ".bin");
        try {
            Files.write(in, src);
            int ch = probeChannels(in);
            short[][] pcm = decode(in, Math.min(Math.max(ch, 1), 2));
            Judge j = judge(pcm);
            List<byte[]> out = new ArrayList<>();
            if ("STEREO".equals(j.layout())) {
                out.add(wav(pcm[agentChannel]));
                out.add(wav(pcm[1 - agentChannel]));
            } else if (j.soloChannel() != null) {
                out.add(wav(pcm[j.soloChannel()]));
            } else {
                out.add(wav(mix(pcm)));
            }
            return new Normalized(j, out);
        } finally { Files.deleteIfExists(in); }
    }

    int probeChannels(Path in) throws IOException, InterruptedException {
        String ffprobe = props.pipeline().ffmpeg().replaceAll("ffmpeg$", "ffprobe");
        Process p = new ProcessBuilder(ffprobe, "-v", "error", "-select_streams", "a:0", "-show_entries", "stream=channels", "-of", "csv=p=0", in.toString()).redirectErrorStream(true).start();
        String s = new String(p.getInputStream().readAllBytes()).trim();
        if (!p.waitFor(60, TimeUnit.SECONDS) || p.exitValue() != 0) throw new IOException("ffprobe 실패: " + s);
        try { return Integer.parseInt(s.split("\\R")[0].trim()); } catch (NumberFormatException e) { throw new IOException("채널 수를 읽지 못함: " + s); }
    }

    short[][] decode(Path in, int ch) throws IOException, InterruptedException {
        Process p = new ProcessBuilder(props.pipeline().ffmpeg(), "-v", "error", "-i", in.toString(), "-ac", String.valueOf(ch), "-ar", String.valueOf(SR), "-f", "s16le", "-acodec", "pcm_s16le", "pipe:1")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        byte[] raw = p.getInputStream().readAllBytes();
        if (!p.waitFor(300, TimeUnit.SECONDS) || p.exitValue() != 0) throw new IOException("ffmpeg 디코딩 실패 (코덱 미지원 또는 손상 파일)");
        ByteBuffer bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        int n = raw.length / 2 / ch;
        short[][] out = new short[ch][n];
        for (int i = 0; i < n; i++) for (int c = 0; c < ch; c++) out[c][i] = bb.getShort();
        return out;
    }

    static Judge judge(short[][] pcm) {
        double dur = pcm[0].length / (double) SR;
        if (pcm.length < 2) return new Judge("MONO", 1, 1, act(pcm[0]), 0, null, "1채널 녹취", dur);
        double aL = act(pcm[0]), aR = act(pcm[1]), corr = corr(pcm[0], pcm[1]);
        if (corr > 0.9) return new Judge("MONO", 2, corr, aL, aR, null, "두 채널이 같은 소리(상관도 " + r2(corr) + ") → 모노로 처리, 화자 분리 필요", dur);
        if (aL < 0.01 && aR >= 0.01) return new Judge("MONO", 2, corr, aL, aR, 1, "왼쪽 채널 무음 → 오른쪽 채널 모노로 처리", dur);
        if (aR < 0.01 && aL >= 0.01) return new Judge("MONO", 2, corr, aL, aR, 0, "오른쪽 채널 무음 → 왼쪽 채널 모노로 처리", dur);
        return new Judge("STEREO", 2, corr, aL, aR, null, "채널별 화자 분리된 스테레오 (상관도 " + r2(corr) + ")", dur);
    }

    /** 20ms 프레임 중 에너지가 전체 피크 대비 일정 이상인 비율 */
    static double act(short[] x) {
        int f = SR / 50, n = x.length / f; if (n == 0) return 0;
        double[] e = new double[n]; double mx = 0;
        for (int i = 0; i < n; i++) { double s = 0; for (int k = 0; k < f; k++) { double v = x[i * f + k] / 32768.0; s += v * v; } e[i] = Math.sqrt(s / f); mx = Math.max(mx, e[i]); }
        if (mx < 0.003) return 0;
        int on = 0; for (double v : e) if (v > Math.max(0.01, mx * 0.1)) on++;
        return on / (double) n;
    }
    static double corr(short[] a, short[] b) {
        int n = Math.min(a.length, b.length); double sa = 0, sb = 0, saa = 0, sbb = 0, sab = 0;
        for (int i = 0; i < n; i++) { double x = a[i], y = b[i]; sa += x; sb += y; saa += x * x; sbb += y * y; sab += x * y; }
        double cov = sab / n - (sa / n) * (sb / n), va = saa / n - (sa / n) * (sa / n), vb = sbb / n - (sb / n) * (sb / n);
        return va <= 0 || vb <= 0 ? 0 : cov / Math.sqrt(va * vb);
    }
    static short[] mix(short[][] p) {
        short[] o = new short[p[0].length];
        for (int i = 0; i < o.length; i++) { int s = 0; for (short[] c : p) s += c[i]; o[i] = (short) (s / p.length); }
        return o;
    }
    static byte[] wav(short[] s) {
        ByteBuffer b = ByteBuffer.allocate(44 + s.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + s.length * 2).put("WAVE".getBytes()).put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(SR).putInt(SR * 2).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(s.length * 2);
        for (short v : s) b.putShort(v);
        return b.array();
    }
    private static double r2(double v) { return Math.round(v * 100) / 100.0; }
}
