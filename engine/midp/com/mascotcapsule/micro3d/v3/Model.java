package com.mascotcapsule.micro3d.v3;

import java.io.IOException;

/** Parsed MBAC model, flattened into arrays consumed by the native rasteriser. */
final class Model {
	int numPatterns, nv, nb, ntri;
	float[] ov, on;
	int[] bcount, bparent; float[] bmat;
	int[] tri, tflag, tcol, tpat; float[] uv;

	private static final int[] SIZES = {8, 10, 13, 16};
	private static final int[] POOL = {0, 0, 4096, 0, 0, -4096, 0, 0};
	private byte[] d; private int pos, end, cache, cached;

	private static final class Poly { int[] idx; int material; float[] uv; int col; boolean isCol; int light, spec, transp; int pattern, face; }

	static Model parse(byte[] data, int off, int len) throws IOException {
		Model m = new Model(); m.d = data; m.pos = off; m.end = off + len;
		m.load();
		m.d = null;
		return m;
	}

	private int ub() throws IOException { if (pos >= end) throw new IOException("EOF"); return d[pos++] & 0xff; }
	private int us() throws IOException { int a = ub(); return a | ub() << 8; }
	private int sh() throws IOException { return (short) us(); }
	private int in() throws IOException { int a = us(); return a | us() << 16; }
	private int ubits(int n) throws IOException {
		if (n > 25) throw new IOException("bad bit size " + n);
		while (n > cached) { cache |= ub() << cached; cached += 8; }
		int r = cache & ~(0xffffffff << n);
		cached -= n; cache >>>= n;
		return r;
	}
	private int bits(int n) throws IOException { int z = 32 - n; return (ubits(n) << z) >> z; }
	private void clr() { cache = 0; cached = 0; }

	private void load() throws IOException {
		if (ub() != 'M' || ub() != 'B') throw new IOException("Not a MBAC file");
		int ver = ub();
		if (ub() != 0 || ver < 2 || ver > 5) throw new IOException("Unsupported MBAC version: " + ver);
		int vf = 1, nf = 0, pf = 1, bf = 1;
		if (ver > 3) { vf = ub(); nf = ub(); pf = ub(); bf = ub(); }
		if (bf != 1) throw new IOException("Unexpected bone format " + bf);
		nv = us(); int pt3 = us(), pt4 = us(); nb = us();
		int ntex = 1, pc3 = 0, pc4 = 0, npat = 1, ncol = 0;
		if (pf >= 3) { pc3 = us(); pc4 = us(); ntex = us(); npat = us(); ncol = us(); }
		if (nv > 21845 || ntex > 16 || npat > 33 || ncol > 256) throw new IOException("MBAC format error nv=" + nv + " tex=" + ntex + " pat=" + npat + " col=" + ncol);
		numPatterns = npat;
		int[][][] pats = new int[npat][ntex + 1][2];
		if (ver == 5) {
			for (int i = 0; i < npat; i++) {
				pats[i][0][0] = us(); pats[i][0][1] = us();
				for (int j = 1; j <= ntex; j++) { pats[i][j][0] = us(); pats[i][j][1] = us(); }
			}
		} else {
			pats[0] = new int[][] {{pc3, pc4}, {pt3, pt4}};
		}
		ov = new float[nv * 3];
		if (vf == 1) { for (int i = 0; i < ov.length; i++) ov[i] = sh(); }
		else if (vf == 2) {
			int i = 0;
			while (i < ov.length) {
				int ch = ubits(8), size = SIZES[ch >> 6], cnt = (ch & 0x3F) + 1;
				if (cnt * 3 > ov.length - i) throw new IOException("Vertex data larger than numVertices");
				for (int k = 0; k < cnt * 3; k++) ov[i++] = bits(size);
			}
		} else throw new IOException("Unexpected vertexFormat " + vf);
		clr();
		if (nf != 0) {
			on = new float[nv * 3];
			if (nf == 1) { for (int i = 0; i < on.length; i++) on[i] = sh(); }
			else if (nf == 2) {
				for (int i = 0; i < nv; i++) {
					int x = ubits(7), y, z;
					if (x == 64) {
						int t = ubits(3); if (t > 5) throw new IOException("Normal read error");
						z = POOL[t++]; y = POOL[t++]; x = POOL[t];
					} else {
						x = (x << 25) >> 19; y = (ubits(7) << 25) >> 19;
						int sign = ubits(1);
						int dq = 4096 * 4096 - x * x - y * y;
						z = dq > 0 ? (int) Math.round(Math.sqrt(dq)) : 0;
						if (sign == 1) z = -z;
					}
					on[i * 3] = x; on[i * 3 + 1] = y; on[i * 3 + 2] = z;
				}
			} else throw new IOException("Unsupported normalFormat " + nf);
		}
		clr();
		Poly[] pcs = new Poly[pc3 + pc4], pts = new Poly[pt3 + pt4];
		if (pcs.length > 0) readPolyC(pcs, pc3, ncol);
		if (pts.length > 0) {
			if (pf == 1) readPolyV1(pts, pt3); else if (pf == 2) readPolyV2(pts, pt3); else if (pf == 3) readPolyV3(pts, pt3);
			else throw new IOException("Unexpected polygonFormat " + pf);
		}
		clr();
		int c3 = 0, c4 = pc3, t3 = 0, t4 = pt3;
		for (int i = 0; i < npat; i++) {
			int[][] p = pats[i]; int pm = i == 0 ? 0 : 1 << i;
			for (int j = 0; j < p[0][0]; j++) pcs[c3++].pattern = pm;
			for (int j = 0; j < p[0][1]; j++) pcs[c4++].pattern = pm;
			for (int j = 0; j < ntex; j++) {
				for (int k = 0; k < p[j + 1][0]; k++) { Poly q = pts[t3++]; q.pattern = pm; q.face = j; }
				for (int k = 0; k < p[j + 1][1]; k++) { Poly q = pts[t4++]; q.pattern = pm; q.face = j; }
			}
		}
		bcount = new int[nb]; bparent = new int[nb]; bmat = new float[nb * 12];
		int sum = 0;
		for (int i = 0; i < nb; i++) {
			bcount[i] = us(); bparent[i] = sh();
			if (bparent[i] < -1 || bparent[i] >= nb) throw new IOException("bad bone parent " + bparent[i]);
			for (int k = 0; k < 12; k++) { int v = sh(); bmat[i * 12 + k] = (k & 3) == 3 ? v : v / 4096f; }
			sum += bcount[i];
		}
		if (sum != nv) throw new IOException("Bones vertices = " + sum + ", but all vertices = " + nv);
		flatten(pts, pcs);
	}

	private void flatten(Poly[] pts, Poly[] pcs) {
		int n = 0;
		for (Poly p : pts) n += p.idx.length / 3;
		for (Poly p : pcs) n += p.idx.length / 3;
		ntri = n; tri = new int[n * 3]; tflag = new int[n]; tcol = new int[n]; tpat = new int[n]; uv = new float[n * 6];
		int t = 0;
		for (int pass = 0; pass < 2; pass++) {
			Poly[] ps = pass == 0 ? pts : pcs;
			for (Poly p : ps) {
				int cnt = p.idx.length / 3;
				for (int k = 0; k < cnt; k++, t++) {
					System.arraycopy(p.idx, k * 3, tri, t * 3, 3);
					int f = p.material & 6;                    // bits 1..2: blend mode
					f |= p.transp != 0 ? 1 : 0;               // bit0: colour-key
					f |= (p.material & 16) != 0 ? 8 : 0;      // bit3: double faced
					if (p.light != 0) f |= 16;
					if (p.spec != 0) f |= 32;
					if (p.isCol) f |= 64;
					f |= (p.face & 15) << 8;
					tflag[t] = f; tcol[t] = p.col; tpat[t] = p.pattern;
					if (p.uv != null) System.arraycopy(p.uv, k * 6, uv, t * 6, 6);
				}
			}
		}
	}

	private static Poly mk(int mat, int[] idx, float[] uv) { Poly p = new Poly(); p.material = mat; p.idx = idx; p.uv = uv; return p; }

	private void readPolyC(Poly[] out, int tris, int ncol) throws IOException {
		int mb = ub(), vb = ub(), cb = ub(), ib = ub(); ub();
		int[] cols = new int[ncol];
		for (int i = 0; i < ncol; i++) { int r = ubits(cb), g = ubits(cb), b = ubits(cb); cols[i] = r << 16 | g << 8 | b; }
		for (int i = 0; i < out.length; i++) {
			int mat = ubits(mb) << 1;
			int a = ubits(vb), b = ubits(vb), c = ubits(vb), dd = i < tris ? -1 : ubits(vb);
			int ci = ubits(ib);
			if (a >= nv || b >= nv || c >= nv || dd >= nv) throw new IOException("index >= numVertices");
			Poly p = dd < 0 ? mk(mat, new int[] {a, b, c}, null) : mk(mat, new int[] {a, b, c, c, b, dd}, null);
			p.isCol = true; p.col = ci < ncol ? cols[ci] : 0; p.light = (mat & 32) >> 5; p.spec = (mat & 64) >> 6;
			out[i] = p;
		}
	}

	private static float[] uvs(int[] u, int[] v, boolean quad) {
		if (!quad) return new float[] {u[0], v[0], u[1], v[1], u[2], v[2]};
		return new float[] {u[0], v[0], u[1], v[1], u[2], v[2], u[2], v[2], u[1], v[1], u[3], v[3]};
	}

	private void readPolyV1(Poly[] out, int tris) throws IOException {
		for (int i = 0; i < out.length; i++) {
			boolean q = i >= tris;
			int material = us();
			int a = us(), b = us(), c = us(), dd = q ? us() : -1;
			if (a >= nv || b >= nv || c >= nv || dd >= nv) throw new IOException("index >= numVertices");
			int k = q ? 4 : 3; int[] u = new int[k], v = new int[k];
			for (int j = 0; j < k; j++) { u[j] = ub(); v[j] = ub(); }
			int mat = (material & 4) << 2 | (material & 2) >> 1;
			Poly p = mk(mat, q ? new int[] {a, b, c, c, b, dd} : new int[] {a, b, c}, uvs(u, v, q));
			p.transp = mat & 1; p.light = 1; out[i] = p;
		}
	}

	private void readPolyV2(Poly[] out, int tris) throws IOException {
		int mb = ub(), vb = ub();
		for (int i = 0; i < out.length; i++) {
			boolean q = i >= tris;
			int mat = ubits(mb);
			int a = ubits(vb), b = ubits(vb), c = ubits(vb), dd = q ? ubits(vb) : -1;
			if (a >= nv || b >= nv || c >= nv || dd >= nv) throw new IOException("index >= numVertices");
			int k = q ? 4 : 3; int[] u = new int[k], v = new int[k];
			for (int j = 0; j < k; j++) { u[j] = ubits(7); v[j] = ubits(7); }
			Poly p = mk(mat, q ? new int[] {a, b, c, c, b, dd} : new int[] {a, b, c}, uvs(u, v, q));
			p.transp = mat & 1; p.light = (mat & 32) >> 5; p.spec = (mat & 64) >> 6; out[i] = p;
		}
	}

	private void readPolyV3(Poly[] out, int tris) throws IOException {
		int mb = ubits(8), vb = ubits(8), uvb = ubits(8); ubits(8);
		for (int i = 0; i < out.length; i++) {
			boolean q = i >= tris;
			int mat = ubits(mb);
			int a = ubits(vb), b = ubits(vb), c = ubits(vb), dd = q ? ubits(vb) : -1;
			if (a >= nv || b >= nv || c >= nv || dd >= nv) throw new IOException("index >= numVertices");
			int k = q ? 4 : 3; int[] u = new int[k], v = new int[k];
			for (int j = 0; j < k; j++) { u[j] = ubits(uvb); v[j] = ubits(uvb); }
			Poly p = mk(mat, q ? new int[] {a, b, c, c, b, dd} : new int[] {a, b, c}, uvs(u, v, q));
			p.transp = mat & 1; p.light = (mat & 32) >> 5; p.spec = (mat & 64) >> 6; out[i] = p;
		}
	}
}
