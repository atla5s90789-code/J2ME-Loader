package javax.microedition.m3g;
public class KeyframeSequence extends Object3D {
	public static final int LINEAR = 176, SLERP = 177, SPLINE = 178, SQUAD = 179, STEP = 180, CONSTANT = 192, LOOP = 193;
	int n, comps, interp, repeat = CONSTANT, duration, vFirst, vLast; int[] times; float[][] vals;
	public KeyframeSequence(int numKeyframes, int numComponents, int interpolation) {
		if (numKeyframes < 1 || numComponents < 1) throw new IllegalArgumentException();
		if (interpolation < LINEAR || interpolation > STEP) throw new IllegalArgumentException();
		n = numKeyframes; comps = numComponents; interp = interpolation; times = new int[n]; vals = new float[n][numComponents]; vLast = n - 1;
	}
	public void setKeyframe(int i, int time, float[] v) {
		if (v == null) throw new NullPointerException();
		if (i < 0 || i >= n) throw new IndexOutOfBoundsException();
		if (v.length < comps) throw new IllegalArgumentException();
		times[i] = time; System.arraycopy(v, 0, vals[i], 0, comps);
	}
	public int getKeyframe(int i, float[] v) { System.arraycopy(vals[i], 0, v, 0, comps); return times[i]; }
	public void setValidRange(int f, int l) { if (f < 0 || f >= n || l < 0 || l >= n) throw new IndexOutOfBoundsException(); vFirst = f; vLast = l; }
	public int getValidRangeFirst() { return vFirst; }
	public int getValidRangeLast() { return vLast; }
	public void setDuration(int d) { if (d < 0) throw new IllegalArgumentException(); duration = d; }
	public int getDuration() { return duration; }
	public void setRepeatMode(int m) { if (m != CONSTANT && m != LOOP) throw new IllegalArgumentException(); repeat = m; }
	public int getRepeatMode() { return repeat; }
	public int getInterpolationType() { return interp; }
	public int getComponentCount() { return comps; }
	public int getKeyframeCount() { return n; }
	private int cnt() { return vLast >= vFirst ? vLast - vFirst + 1 : n - vFirst + vLast + 1; }
	private int at(int k) { return (vFirst + k) % n; }
	int sample(float time, float[] out) {
		int count = cnt();
		if (duration <= 0) { System.arraycopy(vals[vFirst], 0, out, 0, comps); return Integer.MAX_VALUE; }
		float t = time;
		if (repeat == LOOP) { t = t % duration; if (t < 0) t += duration; }
		int tFirst = times[at(0)], tLast = times[at(count - 1)];
		if (repeat == CONSTANT) {
			if (t < tFirst) { System.arraycopy(vals[at(0)], 0, out, 0, comps); return Integer.MAX_VALUE; }
			if (t >= tLast) { System.arraycopy(vals[at(count - 1)], 0, out, 0, comps); return Integer.MAX_VALUE; }
		}
		int k = -1; // segment k: keyframe k to k+1 (indices in valid range, wrapping for LOOP)
		float t0, t1; float[] v0, v1;
		if (repeat == LOOP && (t < tFirst || t >= tLast)) {
			v0 = vals[at(count - 1)]; v1 = vals[at(0)];
			t0 = times[at(count - 1)]; t1 = times[at(0)] + duration;
			if (t < tFirst) t += duration;
		} else {
			for (int i = 0; i < count - 1; i++) if (t >= times[at(i)] && t < times[at(i + 1)]) { k = i; break; }
			if (k < 0) { System.arraycopy(vals[at(count - 1)], 0, out, 0, comps); return Integer.MAX_VALUE; }
			v0 = vals[at(k)]; v1 = vals[at(k + 1)]; t0 = times[at(k)]; t1 = times[at(k + 1)];
		}
		float f = t1 > t0 ? (t - t0) / (t1 - t0) : 0f;
		if (interp == STEP) System.arraycopy(v0, 0, out, 0, comps);
		else if ((interp == SLERP || interp == SQUAD) && comps == 4) slerp(v0, v1, f, out);
		else for (int i = 0; i < comps; i++) out[i] = v0[i] + (v1[i] - v0[i]) * f;
		return Math.max(1, (int) (t1 - t));
	}
	static void slerp(float[] a, float[] b, float f, float[] o) {
		float d = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3];
		float sg = d < 0 ? -1f : 1f; d *= sg;
		float s0, s1;
		if (d > 0.9995f) { s0 = 1f - f; s1 = f * sg; }
		else {
			float th = (float) Math.acos(d), sn = (float) Math.sin(th);
			s0 = (float) Math.sin((1f - f) * th) / sn; s1 = (float) Math.sin(f * th) / sn * sg;
		}
		float l = 0;
		for (int i = 0; i < 4; i++) { o[i] = a[i] * s0 + b[i] * s1; l += o[i] * o[i]; }
		l = (float) Math.sqrt(l); if (l > 0) for (int i = 0; i < 4; i++) o[i] /= l;
	}
}
