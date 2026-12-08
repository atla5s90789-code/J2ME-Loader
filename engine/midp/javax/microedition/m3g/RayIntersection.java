package javax.microedition.m3g;
public class RayIntersection {
	public RayIntersection() {}
	public Node getIntersected() { return null; }
	public float getDistance() { return 0f; }
	public int getSubmeshIndex() { return 0; }
	public float getNormalX() { return 0f; } public float getNormalY() { return 0f; } public float getNormalZ() { return 1f; }
	public float getTextureS(int i) { return 0f; } public float getTextureT(int i) { return 0f; }
	public void getRay(float[] r) { for (int i = 0; i < r.length && i < 6; i++) r[i] = 0f; }
}
