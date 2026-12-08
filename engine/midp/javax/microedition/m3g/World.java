package javax.microedition.m3g;
public class World extends Group {
	Camera camera; Background background;
	public World() {}
	public void setActiveCamera(Camera c) { camera = c; }
	public Camera getActiveCamera() { return camera; }
	public void setBackground(Background b) { background = b; }
	public Background getBackground() { return background; }
	int animateRefs(int time) { int v = super.animateRefs(time); if (background != null) { int c = background.animate(time); if (c < v) v = c; } return v; }
	void collectRefs(java.util.Vector out) { super.collectRefs(out); add(out, camera); add(out, background); }
	public Object3D duplicate() { World w = new World(); w.copyNode(this); dupChildren(w); w.background = background; return w; }
}
