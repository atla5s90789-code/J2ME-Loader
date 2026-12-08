package javax.microedition.m3g;
import java.util.Vector;
public class Mesh extends Node {
	VertexBuffer vb; IndexBuffer[] ibs; Appearance[] aps;
	public Mesh(VertexBuffer v, IndexBuffer[] i, Appearance[] a) { init(v, i, a); }
	public Mesh(VertexBuffer v, IndexBuffer i, Appearance a) { init(v, new IndexBuffer[] {i}, new Appearance[] {a}); }
	void init(VertexBuffer v, IndexBuffer[] i, Appearance[] a) {
		if (v == null || i == null) throw new NullPointerException();
		if (i.length == 0) throw new IllegalArgumentException();
		for (int k = 0; k < i.length; k++) if (i[k] == null) throw new NullPointerException();
		if (a != null && a.length < i.length) throw new IllegalArgumentException();
		vb = v; ibs = new IndexBuffer[i.length]; aps = new Appearance[i.length];
		for (int k = 0; k < i.length; k++) { ibs[k] = i[k]; aps[k] = a == null ? null : a[k]; }
	}
	public VertexBuffer getVertexBuffer() { return vb; }
	public int getSubmeshCount() { return ibs.length; }
	public IndexBuffer getIndexBuffer(int i) { return ibs[i]; }
	public void setAppearance(int i, Appearance a) { aps[i] = a; }
	public Appearance getAppearance(int i) { return aps[i]; }
	float[] deformed() { return null; }
	int animateRefs(int time) {
		int v = Integer.MAX_VALUE, c;
		for (int i = 0; i < aps.length; i++) if (aps[i] != null && (c = aps[i].animate(time)) < v) v = c;
		return v;
	}
	void collectRefs(Vector out) { super.collectRefs(out); if (!out.contains(vb)) out.addElement(vb); for (int i = 0; i < ibs.length; i++) { if (!out.contains(ibs[i])) out.addElement(ibs[i]); if (aps[i] != null && !out.contains(aps[i])) out.addElement(aps[i]); } }
	public Object3D duplicate() { Mesh m = new Mesh(vb, ibs, aps); m.copyNode(this); return m; }
}
