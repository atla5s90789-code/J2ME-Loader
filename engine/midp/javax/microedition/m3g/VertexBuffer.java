package javax.microedition.m3g;
public class VertexBuffer extends Object3D {
	VertexArray pos, nor, col; float pScale = 1f; float[] pBias = new float[3]; int defColor = 0xFFFFFFFF;
	VertexArray[] tex = new VertexArray[8]; float[] tScale = new float[8]; float[][] tBias = new float[8][3];
	int count = -1; float[] restCache; VertexArray restArr; int restVer;
	public VertexBuffer() {}
	private void chk(VertexArray a) { if (count >= 0 && a.getVertexCount() != count) throw new IllegalArgumentException(); }
	private void upd() { count = -1; if (pos != null) count = pos.n; else if (nor != null) count = nor.n; else if (col != null) count = col.n; else for (int i = 0; i < 8; i++) if (tex[i] != null) { count = tex[i].n; break; } }
	public void setPositions(VertexArray a, float scale, float[] bias) {
		if (a != null) { if (a.comps != 3 || (bias != null && bias.length < 3)) throw new IllegalArgumentException(); }
		pos = a; pScale = scale; if (bias != null) { pBias[0] = bias[0]; pBias[1] = bias[1]; pBias[2] = bias[2]; } else { pBias[0] = 0; pBias[1] = 0; pBias[2] = 0; } upd();
	}
	public void setNormals(VertexArray a) { if (a != null && a.comps != 3) throw new IllegalArgumentException(); nor = a; upd(); }
	public void setColors(VertexArray a) { if (a != null && (a.size != 1 || (a.comps != 3 && a.comps != 4))) throw new IllegalArgumentException(); col = a; upd(); }
	public void setTexCoords(int i, VertexArray a, float scale, float[] bias) {
		if (i < 0 || i >= 8) throw new IndexOutOfBoundsException();
		if (a != null && a.comps > 3) throw new IllegalArgumentException();
		tex[i] = a; tScale[i] = scale; if (bias != null) { tBias[i][0] = bias[0]; tBias[i][1] = bias[1]; if (bias.length > 2) tBias[i][2] = bias[2]; } upd();
	}
	public VertexArray getPositions(float[] sb) { if (sb != null) { float[] v = {pScale, pBias[0], pBias[1], pBias[2]}; for (int k = 0; k < sb.length && k < 4; k++) sb[k] = v[k]; } return pos; }
	public VertexArray getNormals() { return nor; }
	public VertexArray getColors() { return col; }
	public VertexArray getTexCoords(int i, float[] sb) { if (i < 0 || i >= 8) throw new IndexOutOfBoundsException(); if (sb != null) { float[] v = {tScale[i], tBias[i][0], tBias[i][1], tBias[i][2]}; for (int k = 0; k < sb.length && k < 4; k++) sb[k] = v[k]; } return tex[i]; }
	public int getVertexCount() { return count < 0 ? 0 : count; }
	public void setDefaultColor(int argb) { defColor = argb; }
	public int getDefaultColor() { return defColor; }
	void collectRefs(java.util.Vector out) { super.collectRefs(out); add(out, pos); add(out, nor); add(out, col); for (int i = 0; i < 8; i++) add(out, tex[i]); }
	public Object3D duplicate() {
		VertexBuffer v = new VertexBuffer(); v.copyBase(this); v.pos = pos; v.nor = nor; v.col = col; v.pScale = pScale; v.pBias = (float[]) pBias.clone(); v.defColor = defColor;
		for (int i = 0; i < 8; i++) { v.tex[i] = tex[i]; v.tScale[i] = tScale[i]; v.tBias[i] = (float[]) tBias[i].clone(); }
		v.count = count; return v;
	}
}
