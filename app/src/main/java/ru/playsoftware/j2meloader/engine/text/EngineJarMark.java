package ru.playsoftware.j2meloader.engine.text;

import android.content.Context;
import android.content.SharedPreferences;

/** Remembers which version of the text table the user was last asked about / built a JAR for. */
public final class EngineJarMark {
	private EngineJarMark() { }

	private static SharedPreferences sp(Context c) {
		return c.getSharedPreferences("engine_text_marks", Context.MODE_PRIVATE);
	}

	public static void mark(Context c, String appPath, TextStore s) {
		sp(c).edit().putInt("h_" + Integer.toHexString(String.valueOf(appPath).hashCode()), s.contentHash()).apply();
	}

	/** True when there are translations that were never offered for a JAR build. */
	public static boolean needsAsk(Context c, String appPath, TextStore s) {
		if (s.translated() == 0) return false;
		return sp(c).getInt("h_" + Integer.toHexString(String.valueOf(appPath).hashCode()), 0) != s.contentHash();
	}
}
