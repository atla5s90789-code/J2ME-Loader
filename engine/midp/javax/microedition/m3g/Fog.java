package javax.microedition.m3g;
public class Fog extends Object3D {
	public static final int EXPONENTIAL = 80, LINEAR = 81;
	int mode = LINEAR, color; float near, far = 1f, density = 1f;
	public Fog() {}
	public void setMode(int m) { if (m != EXPONENTIAL && m != LINEAR) throw new IllegalArgumentException(); mode = m; }
	public int getMode() { return mode; }
	public void setLinear(float n, float f) { near = n; far = f; }
	public float getNearDistance() { return near; }
	public float getFarDistance() { return far; }
	public void setDensity(float d) { if (d < 0) throw new IllegalArgumentException(); density = d; }
	public float getDensity() { return density; }
	public void setColor(int rgb) { color = rgb & 0xFFFFFF; }
	public int getColor() { return color; }
	public Object3D duplicate() { Fog f = new Fog(); f.copyBase(this); f.mode = mode; f.color = color; f.near = near; f.far = far; f.density = density; return f; }
	void setProperty(int p, float[] v, float w) { if (p == AnimationTrack.COLOR) color = Light.rgb(v); else if (p == AnimationTrack.DENSITY) density = v[0]; else if (p == AnimationTrack.NEAR_DISTANCE) near = v[0]; else if (p == AnimationTrack.FAR_DISTANCE) far = v[0]; }
	boolean supports(int p) { return p == AnimationTrack.COLOR || p == AnimationTrack.DENSITY || p == AnimationTrack.NEAR_DISTANCE || p == AnimationTrack.FAR_DISTANCE; }
}
