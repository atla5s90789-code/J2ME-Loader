package javax.microedition.m3g;
public class AnimationController extends Object3D {
	float speed = 1f, weight = 1f, refSeq; int refWorld, start, end;
	public AnimationController() {}
	public void setActiveInterval(int s, int e) { if (s > e) throw new IllegalArgumentException(); start = s; end = e; }
	public int getActiveIntervalStart() { return start; }
	public int getActiveIntervalEnd() { return end; }
	public void setSpeed(float s, int worldTime) { refSeq = sequenceTime(worldTime); refWorld = worldTime; speed = s; }
	public float getSpeed() { return speed; }
	public void setPosition(float seqTime, int worldTime) { refSeq = seqTime; refWorld = worldTime; }
	public float getPosition(int worldTime) { return sequenceTime(worldTime); }
	public int getRefWorldTime() { return refWorld; }
	public void setWeight(float w) { if (w < 0f) throw new IllegalArgumentException(); weight = w; }
	public float getWeight() { return weight; }
	boolean activeAt(int t) { return (start == end) || (t >= start && t < end); }
	float sequenceTime(int t) { return refSeq + speed * (t - refWorld); }
}
