package javax.microedition.media;
import java.io.*;
import javax.microedition.media.control.VolumeControl;
import javax.microedition.media.control.VideoControl;
import javax.microedition.media.control.ToneControl;
import javax.microedition.media.control.RecordControl;
import jvm.Host;
public final class Manager {
	public static final String TONE_DEVICE_LOCATOR = "device://tone";
	private Manager() {}
	static native int open0(byte[] data, String type);
	static native void play0(int h, int loops);
	static native void stop0(int h);
	static native void close0(int h);
	static native void volume0(int h, int level);
	static native boolean playing0(int h);
	public static Player createPlayer(InputStream in, String type) throws IOException, MediaException {
		ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[2048]; int n;
		while ((n = in.read(b, 0, b.length)) > 0) o.write(b, 0, n);
		byte[] d = o.toByteArray();
		if (type != null && type.startsWith("video")) return new VideoImpl(type);
		return new Impl(open0(d, type), type);
	}
	public static Player createPlayer(String locator) throws IOException, MediaException {
		if (locator == null) throw new IllegalArgumentException("locator");
		if (locator.equals(TONE_DEVICE_LOCATOR)) return new TonePlayer();
		if (locator.startsWith("capture://audio") || locator.startsWith("capture://radio")) return new AudioCapturePlayer();
		if (locator.startsWith("capture://video") || locator.startsWith("capture://camera")) return new CameraPlayer(locator);
		if (locator.startsWith("file:")) {
			InputStream in = javax.microedition.io.Connector.openInputStream(locator);
			try { return createPlayer(in, typeOf(locator)); } finally { try { in.close(); } catch (IOException e) {} }
		}
		throw new MediaException("unsupported locator " + locator);
	}
	public static Player createPlayer(InputStream in, String type, int dummy) throws IOException, MediaException { return createPlayer(in, type); }
	static String typeOf(String name) {
		String n = name.toLowerCase();
		if (n.endsWith(".mid") || n.endsWith(".midi")) return "audio/midi";
		if (n.endsWith(".wav")) return "audio/x-wav";
		if (n.endsWith(".mp3")) return "audio/mpeg";
		if (n.endsWith(".amr")) return "audio/amr";
		if (n.endsWith(".aac") || n.endsWith(".m4a")) return "audio/aac";
		if (n.endsWith(".3gp") || n.endsWith(".mp4")) return "video/3gpp";
		return "audio/mpeg";
	}
	public static String[] getSupportedContentTypes(String p) {
		if (p == null) return new String[] { "audio/midi", "audio/sp-midi", "audio/mpeg", "audio/x-wav", "audio/amr", "audio/aac", "video/3gpp", "audio/x-tone-seq", "video/jpeg" };
		if (p.equals("device")) return new String[] { "audio/x-tone-seq" };
		if (p.equals("capture")) return new String[] { "audio/x-wav", "video/jpeg" };
		return new String[] { "audio/midi", "audio/sp-midi", "audio/mpeg", "audio/x-wav", "audio/amr", "audio/aac" };
	}
	public static String[] getSupportedProtocols(String type) { return new String[] { "device", "capture", "file" }; }
	private static int toneH = -1;
	public static synchronized void playTone(int note, int ms, int vol) throws MediaException {
		if (note < 0 || note > 127) throw new IllegalArgumentException("note");
		if (vol < 0) vol = 0; if (vol > 100) vol = 100;
		if (ms <= 0) throw new IllegalArgumentException("duration");
		if (ms > 30000) ms = 30000;
		ByteArrayOutputStream o = new ByteArrayOutputStream();
		TonePcm.tone(o, note, ms, vol);
		if (toneH >= 0) { stop0(toneH); close0(toneH); }
		toneH = open0(TonePcm.wav(o.toByteArray()), "audio/x-wav");
		if (toneH >= 0) play0(toneH, 1);
	}
	/** device://tone : plays a ToneControl sequence. */
	private static class TonePlayer extends Impl implements ToneControl {
		byte[] seq;
		TonePlayer() { super(-1, "audio/x-tone-seq"); }
		public void setSequence(byte[] s) { if (s == null) throw new IllegalArgumentException(); if (state == STARTED || state == CLOSED) throw new IllegalStateException(); seq = s; }
		public void start() throws MediaException {
			if (state == CLOSED) throw new IllegalStateException();
			if (seq == null) throw new IllegalStateException("no sequence");
			if (h < 0) h = open0(TonePcm.wav(TonePcm.sequence(seq)), "audio/x-wav");
			super.start();
		}
		public Control[] getControls() { return new Control[] { this, new VolumeAdapter(this) }; }
		public Control getControl(String t) { if (t != null && t.endsWith("ToneControl")) return this; return super.getControl(t); }
	}
	private static class VolumeAdapter implements VolumeControl {
		final Impl p; VolumeAdapter(Impl p) { this.p = p; }
		public void setMute(boolean m) { p.setMute(m); } public boolean isMuted() { return p.isMuted(); }
		public int setLevel(int v) { return p.setLevel(v); } public int getLevel() { return p.getLevel(); }
	}
	/** capture://audio : microphone through RecordControl. */
	private static class AudioCapturePlayer implements Player, RecordControl {
		int state = UNREALIZED; PlayerListener l; OutputStream out; String loc; boolean rec; ByteArrayOutputStream data = new ByteArrayOutputStream(); int limit = Integer.MAX_VALUE;
		public void realize() { if (state == UNREALIZED) state = REALIZED; }
		public void prefetch() { realize(); if (state == REALIZED) state = PREFETCHED; }
		public void start() throws MediaException { prefetch(); state = STARTED; if (l != null) l.playerUpdate(this, PlayerListener.STARTED, null); }
		public void stop() throws MediaException { if (rec) stopRecord(); if (state == STARTED) { state = PREFETCHED; if (l != null) l.playerUpdate(this, PlayerListener.STOPPED, null); } }
		public void deallocate() { try { stop(); } catch (MediaException e) {} }
		public void close() { try { stop(); } catch (MediaException e) {} state = CLOSED; }
		public long setMediaTime(long t) { return 0; } public long getMediaTime() { return 0; } public int getState() { return state; }
		public long getDuration() { return TIME_UNKNOWN; } public String getContentType() { return "audio/x-wav"; } public void setLoopCount(int c) {}
		public void addPlayerListener(PlayerListener x) { l = x; } public void removePlayerListener(PlayerListener x) { if (l == x) l = null; }
		public Control[] getControls() { return new Control[] { this }; }
		public Control getControl(String t) { return t != null && t.endsWith("RecordControl") ? this : null; }
		public void setRecordStream(OutputStream s) { out = s; loc = null; }
		public void setRecordLocation(String locator) throws IOException, MediaException { loc = locator; out = null; }
		public void startRecord() {
			if (state != STARTED) return;
			try { Host.poll("rec.start", new Host.W().i(8000).done(), 130000L); rec = true; if (l != null) l.playerUpdate(this, "recordStarted", null); } catch (IOException e) { if (l != null) l.playerUpdate(this, PlayerListener.ERROR, e.getMessage()); }
		}
		public void stopRecord() {
			if (!rec) return; rec = false;
			try { byte[] pcm = Host.call("rec.stop", null); data.write(pcm, 0, pcm.length); if (l != null) l.playerUpdate(this, "recordStopped", null); } catch (IOException e) { if (l != null) l.playerUpdate(this, PlayerListener.ERROR, e.getMessage()); }
		}
		public void commit() throws IOException {
			if (rec) stopRecord();
			byte[] w = TonePcm.wavRate(data.toByteArray(), 8000);
			OutputStream o = out;
			if (o == null && loc != null) {
				javax.microedition.io.file.FileConnection f = (javax.microedition.io.file.FileConnection) javax.microedition.io.Connector.open(loc, 3);
				if (!f.exists()) f.create();
				o = f.openOutputStream();
			}
			if (o == null) throw new IOException("no record stream");
			o.write(w, 0, w.length); o.flush(); if (o != out) o.close();
			data = new ByteArrayOutputStream();
		}
		public int setRecordSizeLimit(int size) { limit = size; return size; }
		public void reset() throws IOException { data = new ByteArrayOutputStream(); }
	}
	/** Video is not decoded: the clip is treated as already finished so games continue past intro videos. */
	private static class VideoImpl implements Player, VideoControl {
		final String type; int state = UNREALIZED; PlayerListener l;
		VideoImpl(String t) { type = t; }
		public void realize() { if (state == UNREALIZED) state = REALIZED; }
		public void prefetch() { realize(); if (state == REALIZED) state = PREFETCHED; }
		public void start() throws MediaException {
			prefetch(); state = STARTED;
			final PlayerListener ls = l; final Player self = this;
			new Thread(new Runnable() { public void run() {
				try { Thread.sleep(100); } catch (InterruptedException e) {}
				state = PREFETCHED;
				if (ls != null) ls.playerUpdate(self, PlayerListener.END_OF_MEDIA, null);
			} }).start();
		}
		public void stop() { if (state == STARTED) state = PREFETCHED; }
		public void deallocate() { stop(); }
		public void close() { state = CLOSED; }
		public long setMediaTime(long t) { return t; }
		public long getMediaTime() { return 0; }
		public int getState() { return state; }
		public long getDuration() { return TIME_UNKNOWN; }
		public String getContentType() { return type; }
		public void setLoopCount(int c) {}
		public void addPlayerListener(PlayerListener x) { l = x; }
		public void removePlayerListener(PlayerListener x) { if (l == x) l = null; }
		public Control[] getControls() { return new Control[] { this }; }
		public Control getControl(String t) { return t != null && t.endsWith("VideoControl") ? this : null; }
		public Object initDisplayMode(int m, Object a) { return null; }
		public void setDisplayLocation(int x, int y) {} public int getDisplayX() { return 0; } public int getDisplayY() { return 0; }
		public void setVisible(boolean v) {} public void setDisplaySize(int w, int h) {} public void setDisplayFullScreen(boolean f) {}
		public int getSourceWidth() { return 176; } public int getSourceHeight() { return 144; }
		public int getDisplayWidth() { return 176; } public int getDisplayHeight() { return 144; }
		public byte[] getSnapshot(String t) { return null; }
	}
	private static class Impl implements Player, VolumeControl {
		int h; final String type; int state = UNREALIZED, loops = 1, level = 100, gen; boolean muted; PlayerListener l;
		Impl(int h, String t) { this.h = h; type = t; }
		public void realize() { if (state == UNREALIZED) state = REALIZED; }
		public void prefetch() { realize(); if (state == REALIZED) state = PREFETCHED; }
		public void start() throws MediaException { if (state == CLOSED) throw new IllegalStateException(); prefetch(); state = STARTED; play0(h, loops); if (l != null) l.playerUpdate(this, PlayerListener.STARTED, null); watch(); }
		private void watch() {
			final int g = ++gen; final Impl self = this;
			new Thread(new Runnable() { public void run() {
				try { Thread.sleep(300); } catch (InterruptedException e) {}
				while (self.gen == g && self.state == STARTED) {
					if (!playing0(self.h)) { if (self.gen == g && self.state == STARTED) { self.state = PREFETCHED; if (self.l != null) self.l.playerUpdate(self, PlayerListener.END_OF_MEDIA, new Long(self.getDuration())); } return; }
					try { Thread.sleep(120); } catch (InterruptedException e) { return; }
				}
			} }).start();
		}
		public void stop() { if (state == STARTED) { state = PREFETCHED; gen++; stop0(h); if (l != null) l.playerUpdate(this, PlayerListener.STOPPED, null); } }
		public void deallocate() { stop(); }
		public void close() { gen++; if (h >= 0) { stop0(h); close0(h); } state = CLOSED; if (l != null) l.playerUpdate(this, PlayerListener.CLOSED, null); }
		public long setMediaTime(long t) throws MediaException { try { Host.call("a.seek", new Host.W().i(h).i((int) (t / 1000)).done()); } catch (IOException e) {} return t; }
		public long getMediaTime() { try { return Host.callIn("a.pos", new Host.W().i(h).done()).readInt() * 1000L; } catch (IOException e) { return 0; } }
		public int getState() { if (state == STARTED && !playing0(h)) state = PREFETCHED; return state; }
		public long getDuration() { try { int ms = Host.callIn("a.dur", new Host.W().i(h).done()).readInt(); return ms < 0 ? TIME_UNKNOWN : ms * 1000L; } catch (IOException e) { return TIME_UNKNOWN; } }
		public String getContentType() { return type; }
		public void setLoopCount(int c) { if (c == 0) throw new IllegalArgumentException(); loops = c; }
		public void addPlayerListener(PlayerListener x) { l = x; }
		public void removePlayerListener(PlayerListener x) { if (l == x) l = null; }
		public Control[] getControls() { return new Control[] { this }; }
		public Control getControl(String t) { return t != null && t.endsWith("VolumeControl") ? this : null; }
		public void setMute(boolean m) { muted = m; volume0(h, m ? 0 : level); }
		public boolean isMuted() { return muted; }
		public int setLevel(int v) { level = v < 0 ? 0 : v > 100 ? 100 : v; volume0(h, muted ? 0 : level); return level; }
		public int getLevel() { return level; }
	}
}
