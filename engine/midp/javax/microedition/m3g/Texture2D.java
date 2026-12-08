package javax.microedition.m3g;
public class Texture2D extends Transformable {
	public static final int FILTER_BASE_LEVEL = 208, FILTER_LINEAR = 209, FILTER_NEAREST = 210, WRAP_CLAMP = 240, WRAP_REPEAT = 241,
		FUNC_ADD = 224, FUNC_BLEND = 225, FUNC_DECAL = 226, FUNC_MODULATE = 227, FUNC_REPLACE = 228;
	Image2D image; int blend = FUNC_MODULATE, blendColor, wrapS = WRAP_REPEAT, wrapT = WRAP_REPEAT, levelF = FILTER_BASE_LEVEL, imageF = FILTER_NEAREST;
	public Texture2D(Image2D img) { setImage(img); }
	public void setImage(Image2D img) { if (img == null) throw new NullPointerException(); image = img; }
	public Image2D getImage() { return image; }
	public void setFiltering(int level, int im) { levelF = level; imageF = im; }
	public int getLevelFilter() { return levelF; }
	public int getImageFilter() { return imageF; }
	public void setWrapping(int s, int t) { if (s != WRAP_CLAMP && s != WRAP_REPEAT || t != WRAP_CLAMP && t != WRAP_REPEAT) throw new IllegalArgumentException(); wrapS = s; wrapT = t; }
	public int getWrappingS() { return wrapS; }
	public int getWrappingT() { return wrapT; }
	public void setBlending(int f) { if (f < FUNC_ADD || f > FUNC_REPLACE) throw new IllegalArgumentException(); blend = f; }
	public int getBlending() { return blend; }
	public void setBlendColor(int rgb) { blendColor = rgb & 0xFFFFFF; }
	public int getBlendColor() { return blendColor; }
	void collectRefs(java.util.Vector out) { super.collectRefs(out); add(out, image); }
	public Object3D duplicate() { Texture2D t = new Texture2D(image); t.copyTransformable(this); t.blend = blend; t.blendColor = blendColor; t.wrapS = wrapS; t.wrapT = wrapT; t.levelF = levelF; t.imageF = imageF; return t; }
	void setProperty(int p, float[] v, float w) { if (p == AnimationTrack.COLOR) blendColor = Light.rgb(v); else super.setProperty(p, v, w); }
	boolean supports(int p) { return p == AnimationTrack.COLOR || super.supports(p); }
}
