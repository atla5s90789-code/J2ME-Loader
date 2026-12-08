package javax.microedition.m3g;
public class TriangleStripArray extends IndexBuffer {
	public TriangleStripArray(int first, int[] lengths) { this(null, first, lengths); }
	public TriangleStripArray(int[] indices, int[] lengths) { this(indices, 0, lengths); }
	private TriangleStripArray(int[] indices, int first, int[] lengths) {
		if (lengths == null || (indices == null && false)) throw new NullPointerException();
		int total = 0, nt = 0;
		for (int i = 0; i < lengths.length; i++) { if (lengths[i] < 3) throw new IllegalArgumentException(); total += lengths[i]; nt += lengths[i] - 2; }
		if (indices != null && indices.length < total) throw new IllegalArgumentException();
		tris = new int[nt * 3];
		int p = 0, o = 0;
		for (int s = 0; s < lengths.length; s++) {
			for (int k = 0; k < lengths[s] - 2; k++) {
				int i0 = indices == null ? first + p + k : indices[p + k], i1 = indices == null ? first + p + k + 1 : indices[p + k + 1], i2 = indices == null ? first + p + k + 2 : indices[p + k + 2];
				if ((k & 1) == 0) { tris[o++] = i0; tris[o++] = i1; tris[o++] = i2; } else { tris[o++] = i1; tris[o++] = i0; tris[o++] = i2; }
			}
			p += lengths[s];
		}
	}
	public Object3D duplicate() { TriangleStripArray t = new TriangleStripArray(0, new int[] {3}); t.copyBase(this); t.tris = tris; return t; }
}
