package com.mascotcapsule.micro3d.v3;

import java.io.IOException;

/** One action of an MTRA animation file. */
final class Mtra {
	static final float TO_RAD = (float) (Math.PI / 2048.0);
	int keyframes;
	Bone[] bones;
	float[] mats;
	int[] dynKeys, dynVals;

	static final class Anim {
		int[] keys; float[][] v;
		Anim(int n) { keys = new int[n]; v = new float[n][3]; }
		void set(int i, int k, float x, float y, float z) { keys[i] = k; v[i][0] = x; v[i][1] = y; v[i][2] = z; }
		void get(float f, float[] o) {
			int max = keys.length - 1;
			if (max < 0) { o[0] = o[1] = o[2] = 0; return; }
			if (f >= keys[max]) { o[0] = v[max][0]; o[1] = v[max][1]; o[2] = v[max][2]; return; }
			for (int i = max - 1; i >= 0; i--) {
				int pk = keys[i];
				if (pk > f) continue;
				float[] p = v[i];
				if (pk == f) { o[0] = p[0]; o[1] = p[1]; o[2] = p[2]; return; }
				float[] nx = v[i + 1];
				float dl = (f - pk) / (keys[i + 1] - pk);
				o[0] = p[0] + (nx[0] - p[0]) * dl; o[1] = p[1] + (nx[1] - p[1]) * dl; o[2] = p[2] + (nx[2] - p[2]) * dl;
				return;
			}
			o[0] = v[0][0]; o[1] = v[0][1]; o[2] = v[0][2];
		}
	}

	static final class Roll {
		int[] keys; float[] v;
		Roll(int n) { keys = new int[n]; v = new float[n]; }
		float get(float f) {
			int max = keys.length - 1;
			if (max < 0) return 0;
			if (f >= keys[max]) return v[max];
			for (int i = max - 1; i >= 0; i--) {
				int k = keys[i];
				if (k > f) continue;
				if (k == f) return v[i];
				return v[i] + (v[i + 1] - v[i]) / (keys[i + 1] - k) * (f - k);
			}
			return v[0];
		}
	}

	final class Bone {
		int type, off; Anim translate, rotate, scale; Roll roll; int frame = -1;
		final float[] arr = new float[3];

		void setFrame(int frame) {
			if (this.frame == frame) return;
			this.frame = frame;
			float kf = frame / 65536f;
			float[] m = mats;
			switch (type) {
				case 2:
					translate.get(kf, arr); m[off + 3] = arr[0]; m[off + 7] = arr[1]; m[off + 11] = arr[2];
					rotate.get(kf, arr); rotate(arr[0], arr[1], arr[2]);
					roll(roll.get(kf));
					scale.get(kf, arr);
					m[off] *= arr[0]; m[off + 1] *= arr[1]; m[off + 2] *= arr[2];
					m[off + 4] *= arr[0]; m[off + 5] *= arr[1]; m[off + 6] *= arr[2];
					m[off + 8] *= arr[0]; m[off + 9] *= arr[1]; m[off + 10] *= arr[2];
					break;
				case 3:
					m[off + 3] = translate.v[0][0]; m[off + 7] = translate.v[0][1]; m[off + 11] = translate.v[0][2];
					rotate.get(kf, arr); rotate(arr[0], arr[1], arr[2]);
					roll(roll.v[0]);
					break;
				case 4:
					rotate.get(kf, arr); rotate(arr[0], arr[1], arr[2]);
					roll(roll.get(kf));
					break;
				case 5:
					rotate.get(kf, arr); rotate(arr[0], arr[1], arr[2]);
					break;
				case 6:
					translate.get(kf, arr); m[off + 3] = arr[0]; m[off + 7] = arr[1]; m[off + 11] = arr[2];
					rotate.get(kf, arr); rotate(arr[0], arr[1], arr[2]);
					roll(roll.get(kf));
					break;
				default: break;
			}
		}

		private void rotate(float x, float y, float z) {
			float[] m = mats;
			float rl = 1.0f / (float) Math.sqrt(x * x + y * y + z * z);
			x *= rl; y *= rl; z *= rl;
			float xx = x * x, yy = y * y;
			if (xx > 0.0f || yy > 0.0f) {
				float a = (1.0f - z) / (yy + xx), b = a * -(x * y);
				m[off] = z + yy * a; m[off + 1] = b; m[off + 2] = x;
				m[off + 4] = b; m[off + 5] = z + xx * a; m[off + 6] = y;
				m[off + 8] = -x; m[off + 9] = -y;
			} else {
				m[off] = 1f; m[off + 1] = 0f; m[off + 2] = 0f;
				m[off + 4] = 0f; m[off + 5] = z; m[off + 6] = 0f;
				m[off + 8] = 0f; m[off + 9] = 0f;
			}
			m[off + 10] = z;
		}

		private void roll(float angle) {
			float[] m = mats;
			float s = (float) Math.sin(angle), c = (float) Math.cos(angle);
			float m00 = m[off], m01 = m[off + 1], m10 = m[off + 4], m11 = m[off + 5], m20 = m[off + 8], m21 = m[off + 9];
			m[off] = m00 * c + m01 * s; m[off + 1] = m01 * c - m00 * s;
			m[off + 4] = m10 * c + m11 * s; m[off + 5] = m11 * c - m10 * s;
			m[off + 8] = m20 * c + m21 * s; m[off + 9] = m21 * c - m20 * s;
		}
	}

	// ---- parsing ----
	private static byte[] d; private static int pos, end;
	private static int ub() throws IOException { if (pos >= end) throw new IOException("EOF"); return d[pos++] & 0xff; }
	private static int us() throws IOException { int a = ub(); return a | ub() << 8; }
	private static int sh() throws IOException { return (short) us(); }
	private static int in() throws IOException { int a = us(); return a | us() << 16; }

	static synchronized Mtra[] parse(byte[] data, int off, int len) throws IOException {
		d = data; pos = off; end = off + len;
		try {
			if (ub() != 'M' || ub() != 'T') throw new IOException("Not a MTRA file");
			int ver = ub();
			if (ub() != 0 || ver < 2 || ver > 5) throw new IOException("Unsupported MTRA version " + ver);
			int na = us(), nb = us();
			for (int i = 0; i < 8; i++) us();
			in();
			Mtra[] acts = new Mtra[na];
			for (int a = 0; a < na; a++) {
				Mtra m = new Mtra(); acts[a] = m;
				m.keyframes = us(); m.bones = new Bone[nb]; m.mats = new float[nb * 12];
				for (int b = 0; b < nb; b++) m.bones[b] = m.readBone(b * 12);
				if (ver < 5) continue;
				int cnt = us();
				m.dynKeys = new int[cnt]; m.dynVals = new int[cnt];
				for (int j = 0; j < cnt; j++) { m.dynKeys[j] = us(); m.dynVals[j] = in(); }
			}
			return acts;
		} finally { d = null; }
	}

	private Anim readTrans(boolean scaleUnits) throws IOException {
		int n = us(); Anim a = new Anim(n);
		for (int j = 0; j < n; j++) {
			int k = us(); int x = sh(), y = sh(), z = sh();
			if (scaleUnits) a.set(j, k, x / 4096f, y / 4096f, z / 4096f); else a.set(j, k, x, y, z);
		}
		return a;
	}
	private Roll readRoll() throws IOException {
		int n = us(); Roll r = new Roll(n);
		for (int j = 0; j < n; j++) { r.keys[j] = us(); r.v[j] = sh() * TO_RAD; }
		return r;
	}

	private Bone readBone(int off) throws IOException {
		Bone b = new Bone(); b.type = ub(); b.off = off;
		switch (b.type) {
			case 0:
				for (int k = 0; k < 12; k++) { int v = sh(); mats[off + k] = (k & 3) == 3 ? v : v / 4096f; }
				break;
			case 1:
				mats[off] = 1; mats[off + 5] = 1; mats[off + 10] = 1;
				break;
			case 2:
				b.translate = readTrans(false); b.scale = readTrans(true); b.rotate = readTrans(false); b.roll = readRoll();
				break;
			case 3: {
				b.translate = new Anim(1); b.translate.set(0, 0, sh(), sh(), sh());
				b.rotate = readTrans(false);
				b.roll = new Roll(1); b.roll.v[0] = sh() * TO_RAD;
				break;
			}
			case 4: b.rotate = readTrans(false); b.roll = readRoll(); break;
			case 5: b.rotate = readTrans(false); break;
			case 6: b.translate = readTrans(false); b.rotate = readTrans(false); b.roll = readRoll(); break;
			default: throw new IOException("Animation type " + b.type + " is not supported");
		}
		return b;
	}
}
