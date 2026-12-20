package javax.microedition.location;
public class QualifiedCoordinates extends Coordinates {
	private float hAcc, vAcc;
	public QualifiedCoordinates(double la, double lo, float al, float h, float v) { super(la, lo, al); hAcc = h; vAcc = v; }
	public float getHorizontalAccuracy() { return hAcc; } public float getVerticalAccuracy() { return vAcc; }
	public void setHorizontalAccuracy(float h) { hAcc = h; } public void setVerticalAccuracy(float v) { vAcc = v; }
}
