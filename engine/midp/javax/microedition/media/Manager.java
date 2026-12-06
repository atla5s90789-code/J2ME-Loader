package javax.microedition.media;
import java.io.*;
import javax.microedition.media.control.VolumeControl;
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
		return new Impl(open0(d, type), type);
	}
	public static Player createPlayer(String locator) throws IOException, MediaException { throw new MediaException("unsupported " + locator); }
	public static String[] getSupportedContentTypes(String p) { return new String[] { "audio/midi", "audio/mpeg", "audio/x-wav", "audio/amr" }; }
	public static void playTone(int note, int ms, int vol) {}
	private static class Impl implements Player, VolumeControl {
		final int h; final String type; int state = UNREALIZED, loops = 1, level = 100; boolean muted; PlayerListener l;
		Impl(int h, String t) { this.h = h; type = t; }
		public void realize() { if (state == UNREALIZED) state = REALIZED; }
		public void prefetch() { realize(); if (state == REALIZED) state = PREFETCHED; }
		public void start() throws MediaException { if (state == CLOSED) throw new IllegalStateException(); prefetch(); state = STARTED; play0(h, loops); if (l != null) l.playerUpdate(this, PlayerListener.STARTED, null); }
		public void stop() { if (state == STARTED) { state = PREFETCHED; stop0(h); if (l != null) l.playerUpdate(this, PlayerListener.STOPPED, null); } }
		public void deallocate() { stop(); }
		public void close() { stop0(h); close0(h); state = CLOSED; }
		public long setMediaTime(long t) { return t; }
		public long getMediaTime() { return 0; }
		public int getState() { if (state == STARTED && !playing0(h)) state = PREFETCHED; return state; }
		public long getDuration() { return TIME_UNKNOWN; }
		public String getContentType() { return type; }
		public void setLoopCount(int c) { loops = c; }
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
