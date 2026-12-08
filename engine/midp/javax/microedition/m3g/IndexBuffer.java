package javax.microedition.m3g;
public abstract class IndexBuffer extends Object3D {
	int[] tris;
	IndexBuffer() {}
	public int getIndexCount() { return tris.length; }
	public void getIndices(int[] o) { if (o.length < tris.length) throw new IllegalArgumentException(); System.arraycopy(tris, 0, o, 0, tris.length); }
}
