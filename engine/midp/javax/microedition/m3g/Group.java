package javax.microedition.m3g;
import java.util.Vector;
public class Group extends Node {
	final Vector children = new Vector();
	public Group() {}
	public void addChild(Node n) {
		if (n == null) throw new NullPointerException();
		if (n == this || n instanceof World || n.parent != null) throw new IllegalArgumentException();
		for (Node p = this; p != null; p = p.parent) if (p == n) throw new IllegalArgumentException();
		n.parent = this; children.addElement(n);
	}
	public void removeChild(Node n) { if (n != null && children.removeElement(n)) n.parent = null; }
	public int getChildCount() { return children.size(); }
	public Node getChild(int i) { return (Node) children.elementAt(i); }
	public boolean pick(int scope, float x, float y, Camera cam, RayIntersection ri) { return false; }
	public boolean pick(int scope, float ox, float oy, float oz, float dx, float dy, float dz, RayIntersection ri) { return false; }
	int animateRefs(int time) {
		int v = Integer.MAX_VALUE;
		for (int i = 0; i < children.size(); i++) { int c = ((Node) children.elementAt(i)).animate(time); if (c < v) v = c; }
		return v;
	}
	Object3D find0(int id, int[] g) {
		if (userID == id) return this;
		for (int i = 0; i < children.size(); i++) { Object3D o = ((Node) children.elementAt(i)).find0(id, g); if (o != null) return o; }
		return null;
	}
	void collectRefs(Vector out) { super.collectRefs(out); for (int i = 0; i < children.size(); i++) { Object3D o = (Object3D) children.elementAt(i); if (!out.contains(o)) out.addElement(o); } }
	public Object3D duplicate() { Group g = new Group(); g.copyNode(this); dupChildren(g); return g; }
	void dupChildren(Group g) { for (int i = 0; i < children.size(); i++) g.addChild((Node) ((Node) children.elementAt(i)).duplicate()); }
}
