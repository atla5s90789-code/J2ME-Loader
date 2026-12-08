package javax.microedition.m3g;
public class Appearance extends Object3D {
	int layer; CompositingMode comp; Fog fog; PolygonMode poly; Material mat; Texture2D[] tex = new Texture2D[8];
	public Appearance() {}
	public void setLayer(int l) { layer = l; }
	public int getLayer() { return layer; }
	public void setFog(Fog f) { fog = f; }
	public Fog getFog() { return fog; }
	public void setPolygonMode(PolygonMode p) { poly = p; }
	public PolygonMode getPolygonMode() { return poly; }
	public void setCompositingMode(CompositingMode c) { comp = c; }
	public CompositingMode getCompositingMode() { return comp; }
	public void setTexture(int i, Texture2D t) { if (i < 0 || i >= 8) throw new IndexOutOfBoundsException(); tex[i] = t; }
	public Texture2D getTexture(int i) { return tex[i]; }
	public void setMaterial(Material m) { mat = m; }
	public Material getMaterial() { return mat; }
	int animateRefs(int time) {
		int v = Integer.MAX_VALUE, c;
		if (comp != null && (c = comp.animate(time)) < v) v = c;
		if (fog != null && (c = fog.animate(time)) < v) v = c;
		if (poly != null && (c = poly.animate(time)) < v) v = c;
		if (mat != null && (c = mat.animate(time)) < v) v = c;
		for (int i = 0; i < 8; i++) if (tex[i] != null && (c = tex[i].animate(time)) < v) v = c;
		return v;
	}
	void collectRefs(java.util.Vector out) { super.collectRefs(out); add(out, comp); add(out, fog); add(out, poly); add(out, mat); for (int i = 0; i < 8; i++) add(out, tex[i]); }
	public Object3D duplicate() { Appearance a = new Appearance(); a.copyBase(this); a.layer = layer; a.comp = comp; a.fog = fog; a.poly = poly; a.mat = mat; for (int i = 0; i < 8; i++) a.tex[i] = tex[i]; return a; }
}
