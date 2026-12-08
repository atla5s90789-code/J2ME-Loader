package javax.microedition.m3g;
public abstract class Node extends Transformable {
	public static final int NONE = 144, ORIGIN = 145, X_AXIS = 146, Y_AXIS = 147, Z_AXIS = 148;
	Node parent; boolean render = true, pick = true; float alpha = 1f; int scope = -1;
	int zT = NONE, yT = NONE, xT = NONE, zR = NONE, yR = NONE, xR = NONE; Node zRef, yRef;
	Node() {}
	public Node getParent() { return parent; }
	public void setRenderingEnable(boolean e) { render = e; }
	public boolean isRenderingEnabled() { return render; }
	public void setPickingEnable(boolean e) { pick = e; }
	public boolean isPickingEnabled() { return pick; }
	public void setAlphaFactor(float a) { if (a < 0f || a > 1f) throw new IllegalArgumentException(); alpha = a; }
	public float getAlphaFactor() { return alpha; }
	public void setScope(int s) { scope = s; }
	public int getScope() { return scope; }
	public void setAlignment(Node zr, int zt, Node yr, int yt) { zRef = zr; zT = zt; yRef = yr; yT = yt; }
	public Node getAlignmentReference(int axis) { return axis == Z_AXIS ? zRef : yRef; }
	public int getAlignmentTarget(int axis) { return axis == Z_AXIS ? zT : yT; }
	public void align(Node ref) {}
	Transform toRoot() {
		Transform t = new Transform(), l = new Transform();
		getCompositeTransform(t);
		for (Node p = parent; p != null; p = p.parent) { p.getCompositeTransform(l); Transform.mul(l.m, t.m, t.m); }
		return t;
	}
	Node root() { Node n = this; while (n.parent != null) n = n.parent; return n; }
	public boolean getTransformTo(Node target, Transform out) {
		if (target == null || out == null) throw new NullPointerException();
		if (root() != target.root()) return false;
		Transform a = toRoot(), b = target.toRoot();
		float[] bi = new float[16];
		if (!Transform.inv(b.m, bi)) return false;
		Transform.mul(bi, a.m, out.m);
		return true;
	}
	void copyNode(Node s) { copyTransformable(s); render = s.render; pick = s.pick; alpha = s.alpha; scope = s.scope; }
	void setProperty(int prop, float[] v, float weight) {
		if (prop == AnimationTrack.ALPHA) alpha = v[0] < 0 ? 0 : v[0] > 1 ? 1 : v[0];
		else if (prop == AnimationTrack.VISIBILITY) render = v[0] >= 0.5f;
		else if (prop == AnimationTrack.PICKABILITY) pick = v[0] >= 0.5f;
		else super.setProperty(prop, v, weight);
	}
	boolean supports(int prop) { return prop == AnimationTrack.ALPHA || prop == AnimationTrack.VISIBILITY || prop == AnimationTrack.PICKABILITY || super.supports(prop); }
}
