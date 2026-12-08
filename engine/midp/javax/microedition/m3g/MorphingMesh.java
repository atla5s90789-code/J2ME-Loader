package javax.microedition.m3g;
public class MorphingMesh extends Mesh {
	VertexBuffer[] targets; float[] weights;
	public MorphingMesh(VertexBuffer v, VertexBuffer[] t, IndexBuffer[] i, Appearance[] a) { super(v, i, a); init2(t); }
	public MorphingMesh(VertexBuffer v, VertexBuffer[] t, IndexBuffer i, Appearance a) { super(v, i, a); init2(t); }
	private void init2(VertexBuffer[] t) {
		if (t == null) throw new NullPointerException();
		if (t.length == 0) throw new IllegalArgumentException();
		targets = new VertexBuffer[t.length]; weights = new float[t.length];
		for (int k = 0; k < t.length; k++) { if (t[k] == null) throw new NullPointerException(); targets[k] = t[k]; }
	}
	public int getMorphTargetCount() { return targets.length; }
	public VertexBuffer getMorphTarget(int i) { return targets[i]; }
	public void setWeights(float[] w) { if (w == null) throw new NullPointerException(); if (w.length < weights.length) throw new IllegalArgumentException(); System.arraycopy(w, 0, weights, 0, weights.length); }
	public void getWeights(float[] w) { System.arraycopy(weights, 0, w, 0, weights.length); }
	float[] deformed() {
		float[] base = Graphics3D.decodePositions(vb); float sum = 0;
		for (int i = 0; i < weights.length; i++) sum += weights[i];
		float[] out = new float[base.length];
		for (int i = 0; i < out.length; i++) out[i] = base[i] * (1f - sum);
		for (int k = 0; k < targets.length; k++) {
			if (weights[k] == 0f) continue;
			float[] tg = Graphics3D.decodePositions(targets[k]);
			for (int i = 0; i < out.length && i < tg.length; i++) out[i] += tg[i] * weights[k];
		}
		return out;
	}
	void setProperty(int p, float[] v, float w) { if (p == AnimationTrack.MORPH_WEIGHTS) { for (int i = 0; i < weights.length && i < v.length; i++) weights[i] = v[i]; } else super.setProperty(p, v, w); }
	boolean supports(int p) { return p == AnimationTrack.MORPH_WEIGHTS || super.supports(p); }
	void collectRefs(java.util.Vector out) { super.collectRefs(out); for (int i = 0; i < targets.length; i++) add(out, targets[i]); }
	public Object3D duplicate() { MorphingMesh m = new MorphingMesh(vb, targets, ibs, aps); m.copyNode(this); System.arraycopy(weights, 0, m.weights, 0, weights.length); return m; }
}
