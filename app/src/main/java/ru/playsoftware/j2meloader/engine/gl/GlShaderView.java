package ru.playsoftware.j2meloader.engine.gl;

import android.content.Context;
import android.opengl.GLSurfaceView;

import javax.microedition.khronos.egl.EGL10;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGLContext;
import javax.microedition.khronos.egl.EGLDisplay;

/** GL surface that shows the shaded game frame; asks for an ES 3.x context and falls back to ES 2.0. */
public final class GlShaderView extends GLSurfaceView {
	private static final int EGL_CONTEXT_CLIENT_VERSION = 0x3098;

	public GlShaderView(Context c, GlShaderRenderer renderer) {
		super(c);
		setEGLContextClientVersion(2);
		setEGLContextFactory(new EGLContextFactory() {
			@Override
			public EGLContext createContext(EGL10 egl, EGLDisplay display, EGLConfig config) {
				EGLContext ctx = egl.eglCreateContext(display, config, EGL10.EGL_NO_CONTEXT,
						new int[] {EGL_CONTEXT_CLIENT_VERSION, 3, EGL10.EGL_NONE});
				if (ctx == null || ctx == EGL10.EGL_NO_CONTEXT) {
					ctx = egl.eglCreateContext(display, config, EGL10.EGL_NO_CONTEXT,
							new int[] {EGL_CONTEXT_CLIENT_VERSION, 2, EGL10.EGL_NONE});
				}
				return ctx;
			}

			@Override
			public void destroyContext(EGL10 egl, EGLDisplay display, EGLContext context) {
				egl.eglDestroyContext(display, context);
			}
		});
		setPreserveEGLContextOnPause(false);
		setZOrderMediaOverlay(true);
		setRenderer(renderer);
		setRenderMode(RENDERMODE_WHEN_DIRTY);
	}
}
