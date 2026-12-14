package ru.playsoftware.j2meloader.engine.gl;

/** JNI bridge to the glslang + SPIRV-Cross translator (libslangc.so). */
public final class SlangNative {
	private static boolean loaded;

	public static synchronized boolean init() {
		if (!loaded) {
			try {
				System.loadLibrary("slangc");
				loaded = true;
			} catch (Throwable t) {
				return false;
			}
		}
		ShaderSource.translator = SlangNative::translate;
		return true;
	}

	public static native String translate(String src, int stage);
}
