package ru.playsoftware.j2meloader.engine;

/** JNI bridge to the C++ J2ME engine (see /engine). All calls except nEvent must come from one thread. */
public final class NativeEngine {
	static {
		System.loadLibrary("c++_shared");
		System.loadLibrary("jvmengine");
	}

	private NativeEngine() {
	}

	public static native long nCreate(String libJar, String appJar, String midlet, String dataDir,
									  int w, int h, Object host);

	public static native void nTextConfig(long h, boolean capture, boolean apply, boolean keepJar, boolean keepSize);
	public static native void nTextSetMap(long h, String[] keys, String[] vals, boolean clear);
	public static native String[] nTextTake(long h);
	public static native int nDetectedCols(long h);
	public static native void nSetCheats(long h, String[] cls, String[] field, int[] val);
	public static native boolean[] nTextLive(long h, String[] keys, String[] froms, String[] tos);
	public static native void nSetProps(long h, String props);
	public static native int nFrame(long h, int dtMs, int budgetUs);

	public static native int nFrameSize(long h);

	public static native boolean nCopyFrame(long h, int[] out);

	public static native void nEvent(long h, int type, int a, int b);

	public static native boolean nExited(long h);

	public static native boolean nSave(long h, String path);

	public static native boolean nLoad(long h, String path);

	public static native void nRewindPush(long h);

	public static native boolean nRewindPop(long h, int steps);

	public static native int nRewindSize(long h);
	public static native void nSetRender3d(int div);
	public static native void nSetTextFit(int mode);
	public static native void nSetHd(int hd);

	public static native int nMemFirst(long h, int size, boolean unknown, int value);
	public static native int nMemNext(long h, int mode, int value);
	public static native int[] nMemGet(long h, int max);
	public static native void nMemSet(long h, int addr, int size, int value);
	public static native void nMemFreeze(long h, int addr, int size, int value, boolean on);
	public static native int nMemFrozen(long h);

	public static native void nDestroy(long h);
}
