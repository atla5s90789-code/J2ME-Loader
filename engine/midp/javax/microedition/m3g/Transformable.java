package javax.microedition.m3g;
public abstract class Transformable extends Object3D {
	float tx, ty, tz, sx = 1, sy = 1, sz = 1, qx, qy, qz, qw = 1;
	final Transform gen = new Transform();
	Transformable() {}
	public void setOrientation(float angle, float ax, float ay, float az) {
		float l = (float) Math.sqrt(ax * ax + ay * ay + az * az);
		if (l == 0f) { if (angle == 0f) { qx = qy = qz = 0; qw = 1; return; } throw new IllegalArgumentException(); }
		float h = (float) Math.toRadians(angle) * 0.5f, s = (float) Math.sin(h) / l;
		qx = ax * s; qy = ay * s; qz = az * s; qw = (float) Math.cos(h);
	}
	void setQuat(float x, float y, float z, float w) {
		float l = (float) Math.sqrt(x * x + y * y + z * z + w * w);
		if (l == 0f) { qx = qy = qz = 0; qw = 1; return; }
		qx = x / l; qy = y / l; qz = z / l; qw = w / l;
	}
	public void preRotate(float angle, float ax, float ay, float az) {
		float l = (float) Math.sqrt(ax * ax + ay * ay + az * az); if (l == 0f) return;
		float h = (float) Math.toRadians(angle) * 0.5f, s = (float) Math.sin(h) / l, c = (float) Math.cos(h);
		mulQuat(ax * s, ay * s, az * s, c, qx, qy, qz, qw);
	}
	public void postRotate(float angle, float ax, float ay, float az) {
		float l = (float) Math.sqrt(ax * ax + ay * ay + az * az); if (l == 0f) return;
		float h = (float) Math.toRadians(angle) * 0.5f, s = (float) Math.sin(h) / l, c = (float) Math.cos(h);
		mulQuat(qx, qy, qz, qw, ax * s, ay * s, az * s, c);
	}
	private void mulQuat(float ax, float ay, float az, float aw, float bx, float by, float bz, float bw) {
		setQuat(aw * bx + ax * bw + ay * bz - az * by, aw * by - ax * bz + ay * bw + az * bx, aw * bz + ax * by - ay * bx + az * bw, aw * bw - ax * bx - ay * by - az * bz);
	}
	public void getOrientation(float[] a) {
		float w = qw > 1f ? 1f : qw < -1f ? -1f : qw;
		float ang = (float) Math.toDegrees(2.0 * Math.acos(w));
		float s = (float) Math.sqrt(1.0 - w * w);
		if (s < 1e-6f) { a[0] = 0; a[1] = 0; a[2] = 0; a[3] = 1; } else { a[0] = ang; a[1] = qx / s; a[2] = qy / s; a[3] = qz / s; }
	}
	public void setScale(float x, float y, float z) { sx = x; sy = y; sz = z; }
	public void scale(float x, float y, float z) { sx *= x; sy *= y; sz *= z; }
	public void getScale(float[] a) { a[0] = sx; a[1] = sy; a[2] = sz; }
	public void setTranslation(float x, float y, float z) { tx = x; ty = y; tz = z; }
	public void translate(float x, float y, float z) { tx += x; ty += y; tz += z; }
	public void getTranslation(float[] a) { a[0] = tx; a[1] = ty; a[2] = tz; }
	public void setTransform(Transform t) { if (t == null) gen.setIdentity(); else gen.set(t); }
	public void getTransform(Transform t) { t.set(gen); }
	public void getCompositeTransform(Transform t) {
		float[] r = new float[16];
		Transform.quatToMatrix(qx, qy, qz, qw, r);
		float[] c = new float[16];
		for (int i = 0; i < 3; i++) { c[i * 4] = r[i * 4] * sx; c[i * 4 + 1] = r[i * 4 + 1] * sy; c[i * 4 + 2] = r[i * 4 + 2] * sz; c[i * 4 + 3] = 0; }
		c[3] = tx; c[7] = ty; c[11] = tz; c[12] = 0; c[13] = 0; c[14] = 0; c[15] = 1;
		Transform.mul(c, gen.m, t.m);
	}
	void copyTransformable(Transformable s) { copyBase(s); tx = s.tx; ty = s.ty; tz = s.tz; sx = s.sx; sy = s.sy; sz = s.sz; qx = s.qx; qy = s.qy; qz = s.qz; qw = s.qw; gen.set(s.gen); }
	void setProperty(int prop, float[] v, float weight) {
		switch (prop) {
			case AnimationTrack.TRANSLATION: tx = v[0]; ty = v[1]; tz = v[2]; break;
			case AnimationTrack.SCALE: sx = v[0]; sy = v.length > 1 ? v[1] : v[0]; sz = v.length > 2 ? v[2] : v[0]; break;
			case AnimationTrack.ORIENTATION: setQuat(v[0], v[1], v[2], v[3]); break;
		}
	}
	boolean supports(int prop) { return prop == AnimationTrack.TRANSLATION || prop == AnimationTrack.SCALE || prop == AnimationTrack.ORIENTATION; }
}
