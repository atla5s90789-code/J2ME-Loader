import javax.microedition.lcdui.*;
import javax.microedition.midlet.*;
import javax.microedition.rms.*;
public class TestMidlet extends MIDlet {
	static class C extends Canvas {
		int frames, key; Image img;
		C() {
			img = Image.createImage(32, 32);
			Graphics g = img.getGraphics();
			g.setColor(0xFF8800); g.fillRoundRect(0, 0, 32, 32, 12, 12);
			g.setColor(0x0000FF); g.drawRect(4, 4, 23, 23); g.drawLine(0, 0, 31, 31);
		}
		protected void paint(Graphics g) {
			frames++;
			g.setColor(0x102040); g.fillRect(0, 0, getWidth(), getHeight());
			for (int i = 0; i < 16; i++) { g.setColor(i * 16, 255 - i * 16, 128); g.fillRect(i * 15, 20, 15, 40); }
			g.drawImage(img, 20, 80, Graphics.TOP | Graphics.LEFT);
			for (int t = 1; t < 8; t++) g.drawRegion(img, 0, 0, 32, 16, t, 20 + t * 24, 130, Graphics.TOP | Graphics.LEFT);
			g.setColor(0xFFFFFF); g.drawRoundRect(10, 200, 100, 40, 16, 16);
			g.setColor(0xFFFF00); g.fillRoundRect(130, 200, 80, 40, 20, 20);
			g.setClip(10, 260, 60, 20); g.setColor(0xFF0000); g.fillRect(0, 250, 240, 60);
			g.setClip(0, 0, 240, 320);
			g.setColor(0xFFFFFF); g.drawString("Frame " + frames + " key " + key, 5, 5, Graphics.TOP | Graphics.LEFT);
		}
		protected void keyPressed(int k) { key = k; repaint(); }
	}
	protected void startApp() {
		try {
			RecordStore rs = RecordStore.openRecordStore("save", true);
			int n = rs.getNumRecords();
			System.out.println("records before: " + n);
			if (n == 0) rs.addRecord(new byte[] {1, 2, 3}, 0, 3);
			rs.closeRecordStore();
		} catch (Exception e) { System.out.println("rms " + e); }
		final C c = new C();
		Display.getDisplay(this).setCurrent(c);
		new Thread(new Runnable() { public void run() { for (;;) { try { Thread.sleep(100); } catch (InterruptedException e) {} c.repaint(); } } }).start();
	}
	protected void pauseApp() {}
	protected void destroyApp(boolean u) {}
}
