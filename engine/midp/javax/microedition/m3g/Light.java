package javax.microedition.m3g;
public class Light extends Node {
	public static final int AMBIENT = 128, DIRECTIONAL = 129, OMNI = 130, SPOT = 131;
	int mode = DIRECTIONAL, color = 0xFFFFFF; float intensity = 1f, kc = 1f, kl = 0f, kq = 0f, spotAngle = 45f, spotExp = 0f;
	public Light() {}
	public void setMode(int m) { if (m < AMBIENT || m > SPOT) throw new IllegalArgumentException(); mode = m; }
	public int getMode() { return mode; }
	public void setIntensity(float i) { intensity = i; }
	public float getIntensity() { return intensity; }
	public void setColor(int rgb) { color = rgb & 0xFFFFFF; }
	public int getColor() { return color; }
	public void setAttenuation(float c, float l, float q) { if (c < 0 || l < 0 || q < 0 || (c == 0 && l == 0 && q == 0)) throw new IllegalArgumentException(); kc = c; kl = l; kq = q; }
	public float getConstantAttenuation() { return kc; }
	public float getLinearAttenuation() { return kl; }
	public float getQuadraticAttenuation() { return kq; }
	public void setSpotAngle(float a) { if (a < 0 || a > 90) throw new IllegalArgumentException(); spotAngle = a; }
	public float getSpotAngle() { return spotAngle; }
	public void setSpotExponent(float e) { if (e < 0 || e > 128) throw new IllegalArgumentException(); spotExp = e; }
	public float getSpotExponent() { return spotExp; }
	public Object3D duplicate() { Light l = new Light(); l.copyNode(this); l.mode = mode; l.color = color; l.intensity = intensity; l.kc = kc; l.kl = kl; l.kq = kq; l.spotAngle = spotAngle; l.spotExp = spotExp; return l; }
	void setProperty(int p, float[] v, float w) {
		switch (p) {
			case AnimationTrack.COLOR: color = rgb(v); break;
			case AnimationTrack.INTENSITY: intensity = v[0]; break;
			case AnimationTrack.SPOT_ANGLE: spotAngle = v[0]; break;
			case AnimationTrack.SPOT_EXPONENT: spotExp = v[0]; break;
			default: super.setProperty(p, v, w);
		}
	}
	static int rgb(float[] v) { return (c8(v[0]) << 16) | (c8(v[1]) << 8) | c8(v[2]); }
	static int c8(float f) { int i = (int) (f * 255f + 0.5f); return i < 0 ? 0 : i > 255 ? 255 : i; }
	boolean supports(int p) { return p == AnimationTrack.COLOR || p == AnimationTrack.INTENSITY || p == AnimationTrack.SPOT_ANGLE || p == AnimationTrack.SPOT_EXPONENT || super.supports(p); }
}
