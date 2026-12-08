package javax.microedition.m3g;
public class Background extends Object3D {
	public static final int BORDER = 32, REPEAT = 33;
	int color; boolean colorClear = true, depthClear = true; Image2D image; int modeX = BORDER, modeY = BORDER, cx, cy, cw, ch;
	public Background() {}
	public void setColor(int argb) { color = argb; }
	public int getColor() { return color; }
	public void setColorClearEnable(boolean e) { colorClear = e; }
	public boolean isColorClearEnabled() { return colorClear; }
	public void setDepthClearEnable(boolean e) { depthClear = e; }
	public boolean isDepthClearEnabled() { return depthClear; }
	public void setImage(Image2D i) { image = i; if (i != null && cw == 0) { cw = i.w; ch = i.h; } }
	public Image2D getImage() { return image; }
	public void setImageMode(int x, int y) { modeX = x; modeY = y; }
	public int getImageModeX() { return modeX; }
	public int getImageModeY() { return modeY; }
	public void setCrop(int x, int y, int w, int h) { cx = x; cy = y; cw = w; ch = h; }
	public int getCropX() { return cx; }
	public int getCropY() { return cy; }
	public int getCropWidth() { return cw; }
	public int getCropHeight() { return ch; }
	void collectRefs(java.util.Vector out) { super.collectRefs(out); add(out, image); }
	void setProperty(int p, float[] v, float w) { if (p == AnimationTrack.COLOR) color = 0xFF000000 | Light.rgb(v); }
	boolean supports(int p) { return p == AnimationTrack.COLOR; }
}
