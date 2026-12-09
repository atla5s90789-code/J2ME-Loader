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

	public static native void nDestroy(long h);
}
