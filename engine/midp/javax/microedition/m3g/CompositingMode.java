package javax.microedition.m3g;
public class CompositingMode extends Object3D {
	public static final int ALPHA = 64, ALPHA_ADD = 65, MODULATE = 66, MODULATE_X2 = 67, REPLACE = 68;
	boolean depthTest = true, depthWrite = true, colorWrite = true, alphaWrite = true; int blend = REPLACE; float thr, offF, offU;
	public CompositingMode() {}
	public void setBlending(int m) { if (m < ALPHA || m > REPLACE) throw new IllegalArgumentException(); blend = m; }
	public int getBlending() { return blend; }
	public void setAlphaThreshold(float t) { if (t < 0f || t > 1f) throw new IllegalArgumentException(); thr = t; }
	public float getAlphaThreshold() { return thr; }
	public void setAlphaWriteEnable(boolean e) { alphaWrite = e; }
	public boolean isAlphaWriteEnabled() { return alphaWrite; }
	public void setColorWriteEnable(boolean e) { colorWrite = e; }
	public boolean isColorWriteEnabled() { return colorWrite; }
	public void setDepthTestEnable(boolean e) { depthTest = e; }
	public boolean isDepthTestEnabled() { return depthTest; }
	public void setDepthWriteEnable(boolean e) { depthWrite = e; }
	public boolean isDepthWriteEnabled() { return depthWrite; }
	public void setDepthOffset(float f, float u) { offF = f; offU = u; }
	public float getDepthOffsetFactor() { return offF; }
	public float getDepthOffsetUnits() { return offU; }
	public Object3D duplicate() { CompositingMode c = new CompositingMode(); c.copyBase(this); c.depthTest = depthTest; c.depthWrite = depthWrite; c.colorWrite = colorWrite; c.alphaWrite = alphaWrite; c.blend = blend; c.thr = thr; c.offF = offF; c.offU = offU; return c; }
}
