package javax.microedition.m3g;
public class Sprite3D extends Node {
	boolean scaled; Image2D image; Appearance app; int cx, cy, cw, ch;
	public Sprite3D(boolean scaled, Image2D img, Appearance a) {
		if (img == null || a == null) throw new NullPointerException();
		this.scaled = scaled; image = img; app = a; cw = img.w; ch = img.h;
	}
	public boolean isScaled() { return scaled; }
	public Appearance getAppearance() { return app; }
	public void setAppearance(Appearance a) { if (a == null) throw new NullPointerException(); app = a; }
	public Image2D getImage() { return image; }
	public void setImage(Image2D i) { if (i == null) throw new NullPointerException(); image = i; cx = 0; cy = 0; cw = i.w; ch = i.h; }
	public void setCrop(int x, int y, int w, int h) { cx = x; cy = y; cw = w; ch = h; }
	public int getCropX() { return cx; }
	public int getCropY() { return cy; }
	public int getCropWidth() { return cw; }
	public int getCropHeight() { return ch; }
	int animateRefs(int time) { return app.animate(time); }
	void collectRefs(java.util.Vector out) { super.collectRefs(out); add(out, image); add(out, app); }
	public Object3D duplicate() { Sprite3D s = new Sprite3D(scaled, image, app); s.copyNode(this); s.cx = cx; s.cy = cy; s.cw = cw; s.ch = ch; return s; }
}
