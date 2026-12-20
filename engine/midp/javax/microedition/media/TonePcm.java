package javax.microedition.media;
import java.io.*;
/** Renders MIDP ToneControl sequences and plain tones to 16-bit mono PCM / WAV, so they can be played like any other clip. */
final class TonePcm {
	static final int RATE = 11025;
	private TonePcm() {}
	static byte[] wav(byte[] pcm) {
		int n = pcm.length;
		byte[] w = new byte[44 + n];
		put(w, 0, "RIFF"); le32(w, 4, 36 + n); put(w, 8, "WAVE"); put(w, 12, "fmt "); le32(w, 16, 16);
		w[20] = 1; w[22] = 1; le32(w, 24, RATE); le32(w, 28, RATE * 2); w[32] = 2; w[34] = 16; put(w, 36, "data"); le32(w, 40, n);
		System.arraycopy(pcm, 0, w, 44, n);
		return w;
	}
	static byte[] wavRate(byte[] pcm, int rate) { byte[] w = wav(pcm); le32(w, 24, rate); le32(w, 28, rate * 2); return w; }
	private static void put(byte[] b, int o, String s) { for (int i = 0; i < 4; i++) b[o + i] = (byte) s.charAt(i); }
	private static void le32(byte[] b, int o, int v) { b[o] = (byte) v; b[o + 1] = (byte) (v >> 8); b[o + 2] = (byte) (v >> 16); b[o + 3] = (byte) (v >> 24); }
	static double freq(int note) { return 440.0 * Math.pow(2.0, (note - 69) / 12.0); }
	/** Appends one tone (note < 0 = silence) of the given length. */
	static void tone(ByteArrayOutputStream o, int note, int ms, int vol) {
		int n = (int) ((long) RATE * ms / 1000);
		double f = note < 0 ? 0 : freq(note), amp = 12000.0 * vol / 100.0, step = 2.0 * Math.PI * f / RATE, ph = 0;
		int fade = Math.min(n / 8, RATE / 100);
		for (int i = 0; i < n; i++) {
			double a = amp;
			if (fade > 0) { if (i < fade) a = amp * i / fade; else if (n - i < fade) a = amp * (n - i) / fade; }
			int s = note < 0 ? 0 : (int) (Math.sin(ph) * a);
			ph += step;
			o.write(s & 0xFF); o.write((s >> 8) & 0xFF);
		}
	}
	static byte[] sequence(byte[] seq) throws MediaException {
		ByteArrayOutputStream o = new ByteArrayOutputStream();
		int[] blockStart = new int[128], blockEnd = new int[128];
		int[] st = { 30, 64, 100 };   // tempo, resolution, volume
		run(o, seq, 0, seq.length, st, blockStart, blockEnd, 0);
		return o.toByteArray();
	}
	private static void run(ByteArrayOutputStream o, byte[] s, int p, int end, int[] st, int[] bs, int[] be, int depth) throws MediaException {
		if (depth > 8) throw new MediaException("tone blocks too deep");
		while (p < end) {
			int c = s[p];
			if (c == ToneConst.VERSION) { p += 2; }
			else if (c == ToneConst.TEMPO) { st[0] = s[p + 1] & 0xFF; if (st[0] < 5) st[0] = 5; p += 2; }
			else if (c == ToneConst.RESOLUTION) { st[1] = s[p + 1] & 0xFF; if (st[1] < 1) st[1] = 1; p += 2; }
			else if (c == ToneConst.SET_VOLUME) { st[2] = s[p + 1] & 0x7F; p += 2; }
			else if (c == ToneConst.BLOCK_START) {
				int n = s[p + 1] & 0x7F; int q = p + 2; bs[n] = q;
				while (q < end && !(s[q] == ToneConst.BLOCK_END && (s[q + 1] & 0x7F) == n)) q += (s[q] < 0 && s[q] != -1) ? 2 : 2;
				be[n] = q; p = q + 2;
			}
			else if (c == ToneConst.PLAY_BLOCK) { int n = s[p + 1] & 0x7F; if (be[n] > bs[n]) run(o, s, bs[n], be[n], st, bs, be, depth + 1); p += 2; }
			else if (c == ToneConst.REPEAT) {
				int m = s[p + 1] & 0xFF, note = s[p + 2], d = s[p + 3] & 0xFF;
				for (int i = 0; i < m; i++) tone(o, note, ms(d, st), st[2]);
				p += 4;
			}
			else { int d = s[p + 1] & 0xFF; tone(o, c < 0 ? -1 : c, ms(d, st), st[2]); p += 2; }
			if (o.size() > RATE * 2 * 120) break;
		}
	}
	private static int ms(int d, int[] st) { return (int) (d * 60000L / ((long) st[1] * st[0])); }
	interface ToneConst { byte VERSION = -2, TEMPO = -3, RESOLUTION = -4, BLOCK_START = -5, BLOCK_END = -6, PLAY_BLOCK = -7, SET_VOLUME = -8, REPEAT = -9; }
}
