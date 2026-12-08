package javax.microedition.m3g;
public class Camera extends Node {
	public static final int GENERIC = 48, PARALLEL = 49, PERSPECTIVE = 50;
	int type = GENERIC; float fovy, aspect, near, far; final Transform proj = new Transform();
	public Camera() {}
	public void setParallel(float height, float aspect, float near, float far) {
		if (height <= 0 || aspect <= 0) throw new IllegalArgumentException();
		parallelRaw(height, aspect, near, far);
	}
	void parallelRaw(float height, float aspect, float near, float far) {
		if (height == 0f) height = 1f; if (aspect == 0f) aspect = 1f; if (far == near) far = near + 1f;
		type = PARALLEL; fovy = height; this.aspect = aspect; this.near = near; this.far = far;
		float w = height * aspect, h = height;
		proj.setIdentity();
		proj.m[0] = 2f / w; proj.m[5] = 2f / h; proj.m[10] = -2f / (far - near); proj.m[11] = -(far + near) / (far - near);
	}
	public void setPerspective(float fovy, float aspect, float near, float far) {
		if (fovy <= 0 || fovy >= 180 || aspect <= 0 || near <= 0 || far <= 0) throw new IllegalArgumentException();
		perspectiveRaw(fovy, aspect, near, far);
	}
	void perspectiveRaw(float fovy, float aspect, float near, float far) {
		if (fovy <= 0f || fovy >= 180f) fovy = 60f; if (aspect <= 0f) aspect = 1f; if (near <= 0f) near = 0.01f; if (far <= near) far = near + 1f;
		type = PERSPECTIVE; this.fovy = fovy; this.aspect = aspect; this.near = near; this.far = far;
		float t = (float) Math.tan(Math.toRadians(fovy) * 0.5);
		proj.setIdentity();
		proj.m[0] = 1f / (t * aspect); proj.m[5] = 1f / t; proj.m[10] = -(far + near) / (far - near); proj.m[11] = -2f * far * near / (far - near);
		proj.m[14] = -1f; proj.m[15] = 0f;
	}
	public void setGeneric(Transform t) { if (t == null) throw new NullPointerException(); type = GENERIC; proj.set(t); }
	public int getProjection(Transform t) { if (t != null) t.set(proj); return type; }
	public int getProjection(float[] p) {
		if (p != null) { if (type == GENERIC) throw new IllegalStateException(); p[0] = fovy; p[1] = aspect; p[2] = near; p[3] = far; }
		return type;
	}
	public Object3D duplicate() { Camera c = new Camera(); c.copyNode(this); c.type = type; c.fovy = fovy; c.aspect = aspect; c.near = near; c.far = far; c.proj.set(proj); return c; }
	void setProperty(int prop, float[] v, float w) {
		if (prop == AnimationTrack.FIELD_OF_VIEW && type == PERSPECTIVE) setPerspective(v[0], aspect, near, far);
		else if (prop == AnimationTrack.NEAR_DISTANCE && type != GENERIC) { if (type == PERSPECTIVE) setPerspective(fovy, aspect, v[0], far); else setParallel(fovy, aspect, v[0], far); }
		else if (prop == AnimationTrack.FAR_DISTANCE && type != GENERIC) { if (type == PERSPECTIVE) setPerspective(fovy, aspect, near, v[0]); else setParallel(fovy, aspect, near, v[0]); }
		else super.setProperty(prop, v, w);
	}
	boolean supports(int p) { return p == AnimationTrack.FIELD_OF_VIEW || p == AnimationTrack.NEAR_DISTANCE || p == AnimationTrack.FAR_DISTANCE || super.supports(p); }
}
