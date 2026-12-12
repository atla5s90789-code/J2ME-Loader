package javax.microedition.m3g;
public class Transform {
	final float[] m = new float[16];
	public Transform() { setIdentity(); }
	public Transform(Transform t) { set(t); }
	private static final float[] ID = {1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1};
	public void setIdentity() { System.arraycopy(ID, 0, m, 0, 16); }
	public void set(Transform t) { System.arraycopy(t.m, 0, m, 0, 16); }
	public void set(float[] a) { if (a == null) throw new NullPointerException(); if (a.length < 16) throw new IllegalArgumentException(); System.arraycopy(a, 0, m, 0, 16); }
	public void get(float[] a) { if (a == null) throw new NullPointerException(); if (a.length < 16) throw new IllegalArgumentException(); System.arraycopy(m, 0, a, 0, 16); }
	static void mul(float[] a, float[] b, float[] o) {
		float[] r = new float[16];
		for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++)
			r[i * 4 + j] = a[i * 4] * b[j] + a[i * 4 + 1] * b[4 + j] + a[i * 4 + 2] * b[8 + j] + a[i * 4 + 3] * b[12 + j];
		System.arraycopy(r, 0, o, 0, 16);
	}
	static boolean inv(float[] s, float[] o) { return inv0(s, o); }
	static native boolean inv0(float[] s, float[] o);
	static boolean invJava(float[] s, float[] o) {
		float[] a = new float[32];
		for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) { a[i * 8 + j] = s[i * 4 + j]; a[i * 8 + 4 + j] = i == j ? 1f : 0f; }
		for (int c = 0; c < 4; c++) {
			int p = c; float best = Math.abs(a[c * 8 + c]);
			for (int r = c + 1; r < 4; r++) if (Math.abs(a[r * 8 + c]) > best) { best = Math.abs(a[r * 8 + c]); p = r; }
			if (best < 1e-12f) return false;
			if (p != c) for (int k = 0; k < 8; k++) { float t = a[c * 8 + k]; a[c * 8 + k] = a[p * 8 + k]; a[p * 8 + k] = t; }
			float d = 1f / a[c * 8 + c];
			for (int k = 0; k < 8; k++) a[c * 8 + k] *= d;
			for (int r = 0; r < 4; r++) if (r != c) {
				float f = a[r * 8 + c];
				if (f != 0f) for (int k = 0; k < 8; k++) a[r * 8 + k] -= f * a[c * 8 + k];
			}
		}
		for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) o[i * 4 + j] = a[i * 8 + 4 + j];
		return true;
	}
	public void invert() { float[] r = new float[16]; if (!inv(m, r)) throw new ArithmeticException("Matrix is singular"); System.arraycopy(r, 0, m, 0, 16); }
	public void transpose() { for (int i = 0; i < 4; i++) for (int j = i + 1; j < 4; j++) { float t = m[i * 4 + j]; m[i * 4 + j] = m[j * 4 + i]; m[j * 4 + i] = t; } }
	public void postMultiply(Transform t) { mul(m, t.m, m); }
	public void postScale(float sx, float sy, float sz) {
		for (int i = 0; i < 4; i++) { m[i * 4] *= sx; m[i * 4 + 1] *= sy; m[i * 4 + 2] *= sz; }
	}
	public void postTranslate(float tx, float ty, float tz) {
		for (int i = 0; i < 4; i++) m[i * 4 + 3] += m[i * 4] * tx + m[i * 4 + 1] * ty + m[i * 4 + 2] * tz;
	}
	public void postRotate(float angle, float ax, float ay, float az) {
		float l = (float) Math.sqrt(ax * ax + ay * ay + az * az);
		if (l == 0f) { if (angle == 0f) return; throw new IllegalArgumentException(); }
		ax /= l; ay /= l; az /= l;
		float h = (float) Math.toRadians(angle) * 0.5f, s = (float) Math.sin(h);
		postRotateQuat(ax * s, ay * s, az * s, (float) Math.cos(h));
	}
	public void postRotateQuat(float qx, float qy, float qz, float qw) {
		float l = (float) Math.sqrt(qx * qx + qy * qy + qz * qz + qw * qw);
		if (l == 0f) throw new IllegalArgumentException();
		qx /= l; qy /= l; qz /= l; qw /= l;
		Transform r = new Transform();
		quatToMatrix(qx, qy, qz, qw, r.m);
		postMultiply(r);
	}
	static void quatToMatrix(float x, float y, float z, float w, float[] o) {
		o[0] = 1 - 2 * (y * y + z * z); o[1] = 2 * (x * y - z * w); o[2] = 2 * (x * z + y * w); o[3] = 0;
		o[4] = 2 * (x * y + z * w); o[5] = 1 - 2 * (x * x + z * z); o[6] = 2 * (y * z - x * w); o[7] = 0;
		o[8] = 2 * (x * z - y * w); o[9] = 2 * (y * z + x * w); o[10] = 1 - 2 * (x * x + y * y); o[11] = 0;
		o[12] = 0; o[13] = 0; o[14] = 0; o[15] = 1;
	}
	public void transform(float[] v) {
		if (v == null) throw new NullPointerException();
		if (v.length % 4 != 0) throw new IllegalArgumentException();
		for (int i = 0; i < v.length; i += 4) {
			float x = v[i], y = v[i + 1], z = v[i + 2], w = v[i + 3];
			v[i] = m[0] * x + m[1] * y + m[2] * z + m[3] * w; v[i + 1] = m[4] * x + m[5] * y + m[6] * z + m[7] * w;
			v[i + 2] = m[8] * x + m[9] * y + m[10] * z + m[11] * w; v[i + 3] = m[12] * x + m[13] * y + m[14] * z + m[15] * w;
		}
	}
	public void transform(VertexArray in, float[] out, boolean w) {
		if (in == null || out == null) throw new NullPointerException();
		int n = in.getVertexCount(), c = in.getComponentCount();
		if (out.length < n * 4) throw new IllegalArgumentException();
		float[] v = new float[3];
		for (int i = 0; i < n; i++) {
			v[0] = in.comp(i, 0); v[1] = in.comp(i, 1); v[2] = c > 2 ? in.comp(i, 2) : 0f;
			float ww = w ? 1f : 0f;
			out[i * 4] = m[0] * v[0] + m[1] * v[1] + m[2] * v[2] + m[3] * ww; out[i * 4 + 1] = m[4] * v[0] + m[5] * v[1] + m[6] * v[2] + m[7] * ww;
			out[i * 4 + 2] = m[8] * v[0] + m[9] * v[1] + m[10] * v[2] + m[11] * ww; out[i * 4 + 3] = m[12] * v[0] + m[13] * v[1] + m[14] * v[2] + m[15] * ww;
		}
	}
}
