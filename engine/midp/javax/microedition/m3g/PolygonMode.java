package javax.microedition.m3g;
public class PolygonMode extends Object3D {
	public static final int CULL_BACK = 160, CULL_FRONT = 161, CULL_NONE = 162, SHADE_FLAT = 164, SHADE_SMOOTH = 165, WINDING_CCW = 168, WINDING_CW = 169;
	int cull = CULL_BACK, shade = SHADE_SMOOTH, wind = WINDING_CCW; boolean twoSided, localCam, persp;
	public PolygonMode() {}
	public void setCulling(int m) { if (m < CULL_BACK || m > CULL_NONE) throw new IllegalArgumentException(); cull = m; }
	public int getCulling() { return cull; }
	public void setShading(int m) { if (m != SHADE_FLAT && m != SHADE_SMOOTH) throw new IllegalArgumentException(); shade = m; }
	public int getShading() { return shade; }
	public void setWinding(int m) { if (m != WINDING_CCW && m != WINDING_CW) throw new IllegalArgumentException(); wind = m; }
	public int getWinding() { return wind; }
	public void setTwoSidedLightingEnable(boolean e) { twoSided = e; }
	public boolean isTwoSidedLightingEnabled() { return twoSided; }
	public void setLocalCameraLightingEnable(boolean e) { localCam = e; }
	public boolean isLocalCameraLightingEnabled() { return localCam; }
	public void setPerspectiveCorrectionEnable(boolean e) { persp = e; }
	public boolean isPerspectiveCorrectionEnabled() { return persp; }
	public Object3D duplicate() { PolygonMode p = new PolygonMode(); p.copyBase(this); p.cull = cull; p.shade = shade; p.wind = wind; p.twoSided = twoSided; p.localCam = localCam; p.persp = persp; return p; }
}
