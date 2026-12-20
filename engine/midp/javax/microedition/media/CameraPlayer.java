package javax.microedition.media;
import java.io.*;
import javax.microedition.lcdui.*;
import javax.microedition.media.control.VideoControl;
import jvm.Host;
/** capture://video : the phone camera. Preview is drawn over the game screen (direct video) or inside a Form item (GUI primitive). */
final class CameraPlayer implements Player, VideoControl, Display.Overlay {
	private int state = UNREALIZED, srcW = 320, srcH = 240, dx, dy, dw, dh, mode = -1;
	private boolean visible, fullScreen, sized;
	private PlayerListener l;
	private volatile boolean running;
	private Thread pump;
	private int[] frame; private int fw, fh;
	private Item item;
	CameraPlayer(String locator) {}
	public void realize() throws MediaException {
		if (state != UNREALIZED) return;
		try {
			java.io.DataInputStream d = Host.pollIn("cam.open", null, 130000L);
			srcW = d.readInt(); srcH = d.readInt();
		} catch (IOException e) { throw new MediaException("camera: " + e.getMessage()); }
		if (!sized) { dw = srcW; dh = srcH; }
		state = REALIZED;
	}
	public void prefetch() throws MediaException { realize(); if (state == REALIZED) state = PREFETCHED; }
	public void start() throws MediaException {
		prefetch();
		try { Host.call("cam.start", null); } catch (IOException e) { throw new MediaException("camera: " + e.getMessage()); }
		state = STARTED; running = true;
		Display.overlay = this;
		final CameraPlayer self = this;
		pump = new Thread(new Runnable() { public void run() {
			while (self.running) {
				if (self.visible && self.dw > 0 && self.dh > 0) {
					int w = self.dw, h = self.dh;
					int[] f = new int[w * h];
					int n = Host.host1("cam.frame", new Host.W().i(w).i(h).done(), f);
					if (n > 0) { self.frame = f; self.fw = w; self.fh = h; Display._requestPaint(); if (self.item != null) self.invalidateItem(); }
				}
				try { Thread.sleep(70); } catch (InterruptedException e) { return; }
			}
		} });
		pump.start();
		if (l != null) l.playerUpdate(this, PlayerListener.STARTED, null);
	}
	private void invalidateItem() { if (item instanceof CameraItem) ((CameraItem) item).refresh(); }
	public void stop() throws MediaException {
		if (state != STARTED) return;
		running = false; state = PREFETCHED;
		try { Host.call("cam.stop", null); } catch (IOException e) {}
		if (l != null) l.playerUpdate(this, PlayerListener.STOPPED, null);
	}
	public void deallocate() { try { stop(); } catch (MediaException e) {} }
	public void close() {
		try { stop(); } catch (MediaException e) {}
		try { Host.call("cam.close", null); } catch (IOException e) {}
		if (Display.overlay == this) Display.overlay = null;
		state = CLOSED;
		if (l != null) l.playerUpdate(this, PlayerListener.CLOSED, null);
	}
	public void draw(Graphics g) {
		if (!visible || mode != USE_DIRECT_VIDEO || frame == null) return;
		int w = fw, h = fh;
		if (fullScreen) { g.drawRGB(frame, 0, w, 0, 0, w, h, false); return; }
		g.drawRGB(frame, 0, w, dx, dy, w, h, false);
	}
	public long setMediaTime(long t) { return 0; } public long getMediaTime() { return 0; }
	public int getState() { return state; } public long getDuration() { return TIME_UNKNOWN; }
	public String getContentType() { return "video/jpeg"; } public void setLoopCount(int c) {}
	public void addPlayerListener(PlayerListener x) { l = x; } public void removePlayerListener(PlayerListener x) { if (l == x) l = null; }
	public Control[] getControls() { return new Control[] { this }; }
	public Control getControl(String t) { return t != null && t.endsWith("VideoControl") ? this : null; }
	public Object initDisplayMode(int m, Object arg) {
		if (mode != -1) throw new IllegalStateException("display mode already set");
		if (m == USE_GUI_PRIMITIVE) { mode = m; visible = true; item = new CameraItem(this); return item; }
		if (m == USE_DIRECT_VIDEO) { mode = m; return null; }
		throw new IllegalArgumentException("mode");
	}
	public void setDisplayLocation(int x, int y) { dx = x; dy = y; }
	public int getDisplayX() { return dx; } public int getDisplayY() { return dy; }
	public void setVisible(boolean v) { visible = v; Display._requestPaint(); }
	public void setDisplaySize(int w, int h) throws MediaException { if (w < 1 || h < 1) throw new IllegalArgumentException(); dw = w; dh = h; sized = true; fullScreen = false; }
	public void setDisplayFullScreen(boolean f) throws MediaException {
		fullScreen = f;
		if (f) { dw = Display.screenWidth(); dh = Display.screenHeight(); dx = 0; dy = 0; sized = true; }
	}
	public int getSourceWidth() { return srcW; } public int getSourceHeight() { return srcH; }
	public int getDisplayWidth() { return dw; } public int getDisplayHeight() { return dh; }
	public byte[] getSnapshot(String type) throws MediaException {
		if (state != STARTED) throw new IllegalStateException("player not started");
		String t = type == null ? "jpeg" : type.toLowerCase();
		int png = t.indexOf("png") >= 0 ? 1 : 0;
		int w = 0, h = 0;
		int q = t.indexOf("width=");  if (q >= 0) w = num(t, q + 6);
		q = t.indexOf("height=");     if (q >= 0) h = num(t, q + 7);
		try { return Host.call("cam.snap", new Host.W().i(png).i(w).i(h).done()); } catch (IOException e) { throw new MediaException("snapshot: " + e.getMessage()); }
	}
	private static int num(String s, int p) { int v = 0; while (p < s.length() && s.charAt(p) >= '0' && s.charAt(p) <= '9') { v = v * 10 + (s.charAt(p) - '0'); p++; } return v; }

	/** USE_GUI_PRIMITIVE: the preview as a Form item. */
	static final class CameraItem extends CustomItem {
		final CameraPlayer p;
		CameraItem(CameraPlayer p) { super(null); this.p = p; }
		void refresh() { repaint(); }
		protected int getMinContentWidth() { return 16; } protected int getMinContentHeight() { return 16; }
		protected int getPrefContentWidth(int h) { return p.dw; } protected int getPrefContentHeight(int w) { return p.dh; }
		protected void paint(Graphics g, int w, int h) {
			if (p.frame != null && p.visible) g.drawRGB(p.frame, 0, p.fw, 0, 0, p.fw, p.fh, false);
			else { g.setColor(0x000000); g.fillRect(0, 0, w, h); }
		}
	}
}
