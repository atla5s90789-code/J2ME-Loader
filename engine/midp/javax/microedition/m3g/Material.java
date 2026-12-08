package javax.microedition.m3g;
public class Material extends Object3D {
	public static final int AMBIENT = 1024, DIFFUSE = 2048, EMISSIVE = 4096, SPECULAR = 8192;
	int amb = 0xFF333333, dif = 0xFFCCCCCC, emi = 0, spec = 0; float shin; boolean track;
	public Material() {}
	public void setColor(int target, int argb) {
		if ((target & 0x3C00) == 0) throw new IllegalArgumentException();
		if ((target & AMBIENT) != 0) amb = argb; if ((target & DIFFUSE) != 0) dif = argb; if ((target & EMISSIVE) != 0) emi = argb; if ((target & SPECULAR) != 0) spec = argb;
	}
	public int getColor(int t) { return t == AMBIENT ? amb : t == DIFFUSE ? dif : t == EMISSIVE ? emi : t == SPECULAR ? spec : 0; }
	public void setShininess(float s) { if (s < 0 || s > 128) throw new IllegalArgumentException(); shin = s; }
	public float getShininess() { return shin; }
	public void setVertexColorTrackingEnable(boolean e) { track = e; }
	public boolean isVertexColorTrackingEnabled() { return track; }
	public Object3D duplicate() { Material m = new Material(); m.copyBase(this); m.amb = amb; m.dif = dif; m.emi = emi; m.spec = spec; m.shin = shin; m.track = track; return m; }
	void setProperty(int p, float[] v, float w) {
		int c = 0xFF000000 | Light.rgb(v);
		switch (p) {
			case AnimationTrack.AMBIENT_COLOR: amb = c; break;
			case AnimationTrack.DIFFUSE_COLOR: dif = c; break;
			case AnimationTrack.EMISSIVE_COLOR: emi = c; break;
			case AnimationTrack.SPECULAR_COLOR: spec = c; break;
			case AnimationTrack.SHININESS: shin = v[0]; break;
			case AnimationTrack.ALPHA: dif = (Light.c8(v[0]) << 24) | (dif & 0xFFFFFF); break;
		}
	}
	boolean supports(int p) { return p == AnimationTrack.AMBIENT_COLOR || p == AnimationTrack.DIFFUSE_COLOR || p == AnimationTrack.EMISSIVE_COLOR || p == AnimationTrack.SPECULAR_COLOR || p == AnimationTrack.SHININESS || p == AnimationTrack.ALPHA; }
}
