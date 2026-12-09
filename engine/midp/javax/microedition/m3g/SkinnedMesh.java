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
	float[] outBuf;
	float[] deformed() {
		float[] rest = Graphics3D.decodePositions(vb);
		if (outBuf == null || outBuf.length != rest.length) outBuf = new float[rest.length];
		int ne = bones.size();
		float[] mats = new float[ne * 12]; int[] rg = new int[ne * 3];
		Transform t = new Transform(); float[] m = new float[16];
		for (int e = 0; e < ne; e++) {
			Node b = (Node) bones.elementAt(e);
			int[] r = (int[]) ranges.elementAt(e);
			rg[e * 3] = b.getTransformTo(this, t) ? r[0] : 0; rg[e * 3 + 1] = r[1]; rg[e * 3 + 2] = r[2];
			Transform.mul(t.m, (float[]) binds.elementAt(e), m);
			System.arraycopy(m, 0, mats, e * 12, 12);
		}
		Graphics3D.skin0(rest, outBuf, mats, rg);
		return outBuf;
	}
	public Object3D duplicate() { Group g = (Group) skeleton.duplicate(); SkinnedMesh s = new SkinnedMesh(vb, ibs, aps, g); s.copyNode(this); return s; }
}
