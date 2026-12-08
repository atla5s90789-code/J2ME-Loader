package com.nokia.mid.ui;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;
public class DirectUtils {
	private DirectUtils() {}
	public static DirectGraphics getDirectGraphics(Graphics g) { return new DirectGraphicsImpl(g); }
	public static Image createImage(int w, int h, int argb) {
		Image im = Image.createImage(w, h);
		int[] px = new int[w * h]; for (int i = 0; i < px.length; i++) px[i] = argb;
		im.getGraphics().drawRGB(px, 0, w, 0, 0, w, h, true);
		return im;
	}
	public static Image createImage(byte[] d, int off, int len) { return Image.createImage(d, off, len); }
}
