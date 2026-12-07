package ru.playsoftware.j2meloader.engine;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.Charset;
import java.util.HashMap;

/** Callbacks used by the native engine: log, glyph rendering, charsets and audio. */
public final class EngineHost {
	private static final String TAG = "J2ME";
	private final File cacheDir;
	private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final HashMap<Integer, Player> players = new HashMap<>();
	private int nextPlayer = 1;
	// MediaPlayer.prepare() can block for hundreds of ms; never do it on the engine thread
	private final java.util.concurrent.ExecutorService audioExec = java.util.concurrent.Executors.newSingleThreadExecutor();

	private static final class Player {
		MediaPlayer mp;
		File file;
		int loops = 1;
		int volume = 100;
		boolean playing;
	}

	public EngineHost(File cacheDir) {
		this.cacheDir = cacheDir;
		paint.setColor(0xFFFFFFFF);
	}

	/** Called once when the game needs an API the new engine lacks (e.g. M3G 3D). */
	public volatile java.util.function.Consumer<String> onUnsupported;
	private boolean unsupportedSent;

	public void log(int level, String msg) {
		if (level >= 3 && !unsupportedSent && onUnsupported != null && msg.contains("javax/microedition/m3g/")) {
			unsupportedSent = true;
			onUnsupported.accept("3D (M3G / JSR-184)");
		}
		if (level >= 3) Log.e(TAG, msg);
		else if (level == 2) Log.w(TAG, msg);
		else Log.i(TAG, msg);
	}

	/** @return {w, h, bearingX, ascentRows, advance, alpha...} or null. */
	public int[] glyph(int ch, int px, boolean bold) {
		try {
			paint.setTextSize(px * 0.92f);
			paint.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
			String s = String.valueOf((char) ch);
			int adv = Math.round(paint.measureText(s));
			if (ch == ' ' || adv <= 0) return new int[]{0, 0, 0, 0, Math.max(adv, px / 3)};
			Paint.FontMetrics fm = paint.getFontMetrics();
			int asc = (int) Math.ceil(-fm.ascent);
			int h = asc + (int) Math.ceil(fm.descent) + 1;
			int w = adv + 2;
			Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
			new Canvas(b).drawText(s, 0, asc, paint);
			int[] px32 = new int[w * h];
			b.getPixels(px32, 0, w, 0, 0, w, h);
			b.recycle();
			int[] out = new int[5 + w * h];
			out[0] = w;
			out[1] = h;
			out[2] = 0;
			out[3] = asc;
			out[4] = adv;
			for (int i = 0; i < px32.length; i++) out[5 + i] = px32[i] >>> 24;
			return out;
		} catch (Throwable t) {
			return null;
		}
	}

	public char[] decode(byte[] data, String enc) {
		try {
			return new String(data, Charset.forName(enc)).toCharArray();
		} catch (Throwable t) {
			return null;
		}
	}

	public byte[] encode(char[] chars, String enc) {
		try {
			return new String(chars).getBytes(Charset.forName(enc));
		} catch (Throwable t) {
			return null;
		}
	}

	// ---- audio ------------------------------------------------------------------------
	public synchronized int audioOpen(byte[] data, String type) {
		try {
			String ext = ".bin";
			if (type != null) {
				if (type.contains("midi") || type.contains("mid")) ext = ".mid";
				else if (type.contains("mpeg") || type.contains("mp3")) ext = ".mp3";
				else if (type.contains("wav")) ext = ".wav";
				else if (type.contains("amr")) ext = ".amr";
			}
			if (ext.equals(".bin") && data.length > 4) {
				if (data[0] == 'M' && data[1] == 'T') ext = ".mid";
				else if (data[0] == 'R' && data[1] == 'I') ext = ".wav";
			}
			Player p = new Player();
			p.file = File.createTempFile("snd", ext, cacheDir);
			try (FileOutputStream out = new FileOutputStream(p.file)) {
				out.write(data);
			}
			int id = nextPlayer++;
			players.put(id, p);
			return id;
		} catch (Throwable t) {
			Log.w(TAG, "audioOpen failed", t);
			return -1;
		}
	}

	private MediaPlayer prepare(Player p) throws Exception {
		if (p.mp == null) {
			MediaPlayer mp = new MediaPlayer();
			mp.setDataSource(p.file.getAbsolutePath());
			mp.prepare();
			p.mp = mp;
			mp.setOnCompletionListener(m -> {
				synchronized (EngineHost.this) {
					if (p.loops > 1) {
						p.loops--;
						m.seekTo(0);
						m.start();
					} else {
						p.playing = false;
					}
				}
			});
		}
		return p.mp;
	}

	public synchronized void audioPlay(int h, int loops) {
		Player p = players.get(h);
		if (p == null) return;
		p.loops = loops;
		p.playing = true;
		audioExec.execute(() -> {
			try {
				synchronized (EngineHost.this) {
					if (players.get(h) != p) return;
				}
				MediaPlayer mp = prepare(p);
				synchronized (EngineHost.this) {
					if (players.get(h) != p || !p.playing) return;
					mp.setLooping(p.loops < 0);
					float v = p.volume / 100f;
					mp.setVolume(v, v);
					mp.seekTo(0);
					mp.start();
				}
			} catch (Throwable t) {
				Log.w(TAG, "audioPlay failed", t);
				synchronized (EngineHost.this) {
					p.playing = false;
				}
			}
		});
	}

	public synchronized void audioStop(int h) {
		Player p = players.get(h);
		if (p == null || p.mp == null) return;
		try {
			if (p.mp.isPlaying()) p.mp.pause();
		} catch (Throwable ignored) {
		}
		p.playing = false;
	}

	public synchronized void audioClose(int h) {
		Player p = players.remove(h);
		if (p == null) return;
		try {
			if (p.mp != null) p.mp.release();
		} catch (Throwable ignored) {
		}
		//noinspection ResultOfMethodCallIgnored
		p.file.delete();
	}

	public synchronized void audioVolume(int h, int level) {
		Player p = players.get(h);
		if (p == null) return;
		p.volume = level;
		try {
			if (p.mp != null) p.mp.setVolume(level / 100f, level / 100f);
		} catch (Throwable ignored) {
		}
	}

	public synchronized boolean audioPlaying(int h) {
		Player p = players.get(h);
		return p != null && p.playing;
	}

	public synchronized void pauseAudio(boolean pause) {
		for (Player p : players.values()) {
			try {
				if (p.mp == null) continue;
				if (pause && p.mp.isPlaying()) p.mp.pause();
				else if (!pause && p.playing) p.mp.start();
			} catch (Throwable ignored) {
			}
		}
	}

	public synchronized void releaseAll() {
		for (Integer id : new java.util.ArrayList<>(players.keySet())) audioClose(id);
	}
}
