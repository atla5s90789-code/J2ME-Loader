package javax.microedition.m3g;
public class VertexArray extends Object3D {
	int n, comps, size, ver; byte[] b; short[] s;
	public VertexArray(int numVertices, int numComponents, int componentSize) {
		if (numVertices < 1 || numVertices > 65535 || numComponents < 2 || numComponents > 4 || componentSize < 1 || componentSize > 2) throw new IllegalArgumentException();
		n = numVertices; comps = numComponents; size = componentSize;
		if (size == 1) b = new byte[n * comps]; else s = new short[n * comps];
	}
	public int getVertexCount() { return n; }
	public int getComponentCount() { return comps; }
	public int getComponentType() { return size; }
	float comp(int v, int c) { return size == 1 ? b[v * comps + c] : s[v * comps + c]; }
	public void set(int first, int count, byte[] v) {
		if (v == null) throw new NullPointerException();
		if (size != 1 || count < 0 || first < 0 || first + count > n || v.length < count * comps) throw new IllegalArgumentException();
		System.arraycopy(v, 0, b, first * comps, count * comps); ver++;
	}
	public void set(int first, int count, short[] v) {
		if (v == null) throw new NullPointerException();
		if (size != 2 || count < 0 || first < 0 || first + count > n || v.length < count * comps) throw new IllegalArgumentException();
		System.arraycopy(v, 0, s, first * comps, count * comps); ver++;
	}
	public void get(int first, int count, byte[] o) {
		if (size != 1 || count < 0 || first < 0 || first + count > n || o.length < count * comps) throw new IllegalArgumentException();
		System.arraycopy(b, first * comps, o, 0, count * comps);
	}
	public void get(int first, int count, short[] o) {
		if (size != 2 || count < 0 || first < 0 || first + count > n || o.length < count * comps) throw new IllegalArgumentException();
		System.arraycopy(s, first * comps, o, 0, count * comps);
	}
	public Object3D duplicate() { VertexArray v = new VertexArray(n, comps, size); v.copyBase(this); if (size == 1) System.arraycopy(b, 0, v.b, 0, b.length); else System.arraycopy(s, 0, v.s, 0, s.length); return v; }
}
