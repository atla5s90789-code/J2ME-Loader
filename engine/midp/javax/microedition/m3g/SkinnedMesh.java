package javax.microedition.m3g;
import java.util.Vector;
public class SkinnedMesh extends Mesh {
	Group skeleton; final Vector bones = new Vector(), binds = new Vector(), ranges = new Vector();
	public SkinnedMesh(VertexBuffer v, IndexBuffer[] i, Appearance[] a, Group skel) { super(v, i, a); init2(skel); }
	public SkinnedMesh(VertexBuffer v, IndexBuffer i, Appearance a, Group skel) { super(v, i, a); init2(skel); }
	private void init2(Group skel) {
		if (skel == null) throw new NullPointerException();
		if (skel.parent != null || skel instanceof World) throw new IllegalArgumentException();
		skeleton = skel; skel.parent = this; skinChildren.addElement(skel);
	}
	final Vector skinChildren = new Vector();
	public Group getSkeleton() { return skeleton; }
	public void addTransform(Node bone, int weight, int first, int count) {
		if (bone == null) throw new NullPointerException();
		if (weight <= 0 || count <= 0 || first < 0 || first + count > vb.getVertexCount()) throw new IllegalArgumentException();
		Transform t = new Transform();
		if (!bone.getTransformTo(this, t)) t.setIdentity();
		float[] inv = new float[16];
		Transform.inv(t.m, inv);
		bones.addElement(bone); binds.addElement(inv); ranges.addElement(new int[] {weight, first, count});
	}
	public void getBoneTransform(Node bone, Transform t) {
		for (int i = 0; i < bones.size(); i++) if (bones.elementAt(i) == bone) { t.set((float[]) binds.elementAt(i)); t.invert(); return; }
		throw new IllegalArgumentException();
	}
	public int getBoneVertices(Node bone, int[] idx, float[] w) {
		int n = 0;
		for (int i = 0; i < bones.size(); i++) if (bones.elementAt(i) == bone) {
			int[] r = (int[]) ranges.elementAt(i);
			for (int k = 0; k < r[2]; k++) { if (idx != null) idx[n] = r[1] + k; if (w != null) w[n] = r[0]; n++; }
		}
		return n;
	}
	int animateRefs(int time) { int v = super.animateRefs(time), c = skeleton.animate(time); return c < v ? c : v; }
	float[] deformed() {
		int n = vb.getVertexCount();
		float[] rest = Graphics3D.decodePositions(vb), out = new float[n * 3], ws = new float[n];
		float[] cur = new float[16], m = new float[16];
		Transform t = new Transform();
		for (int e = 0; e < bones.size(); e++) {
			Node b = (Node) bones.elementAt(e);
			if (!b.getTransformTo(this, t)) continue;
			Transform.mul(t.m, (float[]) binds.elementAt(e), m);
			int[] r = (int[]) ranges.elementAt(e);
			float w = r[0];
			for (int v = r[1]; v < r[1] + r[2]; v++) {
				float x = rest[v * 3], y = rest[v * 3 + 1], z = rest[v * 3 + 2];
				out[v * 3] += w * (m[0] * x + m[1] * y + m[2] * z + m[3]);
				out[v * 3 + 1] += w * (m[4] * x + m[5] * y + m[6] * z + m[7]);
				out[v * 3 + 2] += w * (m[8] * x + m[9] * y + m[10] * z + m[11]);
				ws[v] += w;
			}
		}
		for (int v = 0; v < n; v++) {
			if (ws[v] > 0f) { out[v * 3] /= ws[v]; out[v * 3 + 1] /= ws[v]; out[v * 3 + 2] /= ws[v]; }
			else { out[v * 3] = rest[v * 3]; out[v * 3 + 1] = rest[v * 3 + 1]; out[v * 3 + 2] = rest[v * 3 + 2]; }
		}
		return out;
	}
	void collectRefs(java.util.Vector out) { super.collectRefs(out); add(out, skeleton); for (int i = 0; i < bones.size(); i++) add(out, (Object3D) bones.elementAt(i)); }
	public Object3D duplicate() { Group g = (Group) skeleton.duplicate(); SkinnedMesh s = new SkinnedMesh(vb, ibs, aps, g); s.copyNode(this); return s; }
}
