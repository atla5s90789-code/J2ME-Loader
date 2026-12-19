package ru.playsoftware.j2meloader.engine;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import ru.playsoftware.j2meloader.config.Config;
import ru.playsoftware.j2meloader.util.Constants;

/** Which engine runs a game: the old J2ME-Loader one or the new engine. Stored per game. */
public final class EngineChoice {
	private EngineChoice() { }

	private static SharedPreferences prefs(Context c) {
		return c.getSharedPreferences("engine_choice", Context.MODE_PRIVATE);
	}

	public static boolean isNew(Context c, String path) {
		return prefs(c).getBoolean(path, false);
	}

	public static boolean isSet(Context c, String path) {
		return prefs(c).contains(path);
	}

	public static void set(Context c, String path, boolean useNew) {
		prefs(c).edit().putBoolean(path, useNew).apply();
	}

	/** Starts the game with the engine chosen for it. */
	public static void launch(Context c, String title, String path) {
		if (isNew(c, path)) {
			Intent i = new Intent(c, EngineActivity.class);
			i.putExtra(EngineActivity.EXTRA_APP_PATH, path);
			i.putExtra(Constants.KEY_MIDLET_NAME, title);
			c.startActivity(i);
		} else {
			Config.startApp(c, title, path, false);
		}
	}

	public interface Done { void run(boolean useNew); }

	/** Asks which engine to use for this game and remembers the answer. */
	public static void ask(Context c, String title, String path, Done done) {
		final boolean cur = isNew(c, path);
		new AlertDialog.Builder(c, AlertDialog.THEME_DEVICE_DEFAULT_LIGHT)
				.setTitle(title != null ? title : "Pilih engine")
				.setMessage("Jalankan game ini dengan engine mana?\n\nEngine baru: save state, rewind, HD 2x/3x, cheat, editor teks, UI Sony Ericsson.\nEngine lama: J2ME-Loader asli.")
				.setPositiveButton("Engine baru" + (cur ? " (sekarang)" : ""), (d, w) -> { set(c, path, true); if (done != null) done.run(true); })
				.setNegativeButton("Engine lama" + (!cur && isSet(c, path) ? " (sekarang)" : ""), (d, w) -> { set(c, path, false); if (done != null) done.run(false); })
				.setOnCancelListener(d -> { if (!isSet(c, path)) set(c, path, false); if (done != null) done.run(isNew(c, path)); })
				.show();
	}
}
