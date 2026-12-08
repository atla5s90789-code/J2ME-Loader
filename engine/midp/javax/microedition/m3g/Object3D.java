package javax.microedition.m3g;
import java.util.Vector;
public abstract class Object3D {
	int userID; Object userObject; Vector tracks;
	Object3D() {}
	public final int getUserID() { return userID; }
	public final void setUserID(int id) { userID = id; }
	public final Object getUserObject() { return userObject; }
	public final void setUserObject(Object o) { userObject = o; }
	public void addAnimationTrack(AnimationTrack t) {
		if (t == null) throw new NullPointerException();
		if (!t.accepts(this)) throw new IllegalArgumentException("incompatible track");
		if (tracks == null) tracks = new Vector();
		if (tracks.contains(t)) throw new IllegalArgumentException();
		tracks.addElement(t);
	}
	public AnimationTrack getAnimationTrack(int i) { if (tracks == null) throw new IndexOutOfBoundsException(); return (AnimationTrack) tracks.elementAt(i); }
	public int getAnimationTrackCount() { return tracks == null ? 0 : tracks.size(); }
	public void removeAnimationTrack(AnimationTrack t) { if (tracks != null) tracks.removeElement(t); }
	public final int animate(int time) {
		int validity = Integer.MAX_VALUE;
		if (tracks != null) {
			for (int i = 0; i < tracks.size(); i++) {
				AnimationTrack t = (AnimationTrack) tracks.elementAt(i);
				AnimationController c = t.getController();
				if (c == null || !c.activeAt(time)) continue;
				float[] val = new float[t.getKeyframeSequence().getComponentCount()];
				int v = t.getKeyframeSequence().sample(c.sequenceTime(time), val);
				float wgt = c.getWeight();
				if (wgt != 0f) setProperty(t.getTargetProperty(), val, wgt);
				if (v < validity) validity = v;
			}
		}
		int cv = animateRefs(time);
		return cv < validity ? cv : validity;
	}
	int animateRefs(int time) { return Integer.MAX_VALUE; }
	void setProperty(int prop, float[] v, float weight) {}
	boolean supports(int prop) { return false; }
	Object3D find0(int id, int[] guard) { return userID == id ? this : null; }
	public final Object3D find(int id) {
		Vector seen = new Vector(); seen.addElement(this);
		for (int i = 0; i < seen.size(); i++) {
			Object3D o = (Object3D) seen.elementAt(i);
			if (o.userID == id) return o;
			o.collectRefs(seen);
		}
		return null;
	}
	void refs(Vector out) { if (!out.contains(this)) out.addElement(this); }
	public final int getReferences(Object3D[] refs) {
		Vector v = new Vector(); collectRefs(v);
		if (refs != null) { if (refs.length < v.size()) throw new IllegalArgumentException(); for (int i = 0; i < v.size(); i++) refs[i] = (Object3D) v.elementAt(i); }
		return v.size();
	}
	static void add(Vector out, Object3D o) { if (o != null && !out.contains(o)) out.addElement(o); }
	void collectRefs(Vector out) { if (tracks != null) for (int i = 0; i < tracks.size(); i++) { Object3D o = (Object3D) tracks.elementAt(i); if (!out.contains(o)) out.addElement(o); } }
	public Object3D duplicate() { throw new UnsupportedOperationException(); }
	void copyBase(Object3D src) { userID = src.userID; userObject = src.userObject; if (src.tracks != null) tracks = (Vector) src.tracks.clone(); }
}
