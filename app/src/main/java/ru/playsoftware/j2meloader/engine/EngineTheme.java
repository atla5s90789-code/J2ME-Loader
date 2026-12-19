package ru.playsoftware.j2meloader.engine;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;

/** Colour themes of the engine UI (dialogs, save-state picker, on-screen controls). */
public final class EngineTheme {
	public static final String[] NAMES = {"Biru terang", "Putih (terang)", "Hijau", "Ungu", "Oranye", "Gelap (lama)", "Sony Ericsson Walkman"};

	public static final int SE = 6;

	public final boolean light;
	public final int bg, card, text, sub, accent, btnFill, btnPress, btnStroke, btnText;

	private EngineTheme(boolean light, int bg, int card, int text, int sub, int accent, int btnFill, int btnPress, int btnStroke, int btnText) {
		this.light = light; this.bg = bg; this.card = card; this.text = text; this.sub = sub; this.accent = accent;
		this.btnFill = btnFill; this.btnPress = btnPress; this.btnStroke = btnStroke; this.btnText = btnText;
	}

	private static final EngineTheme[] ALL = {
			new EngineTheme(false, 0xFF2A5F96, 0xFF3F7FC4, 0xFFFFFFFF, 0xFFD6E8FA, 0xFF8FD0FF, 0x883F7FC4, 0xCC8FD0FF, 0xFFCDE9FF, 0xFFFFFFFF),
			new EngineTheme(true, 0xFFEEF2F7, 0xFFFFFFFF, 0xFF16202B, 0xFF52606D, 0xFF1976D2, 0x99FFFFFF, 0xCC90CAF9, 0xFF1976D2, 0xFF0D2B4A),
			new EngineTheme(false, 0xFF2C7A52, 0xFF3FA06E, 0xFFFFFFFF, 0xFFD7F5E4, 0xFF8EF5BE, 0x883FA06E, 0xCC8EF5BE, 0xFFCFFBE3, 0xFFFFFFFF),
			new EngineTheme(false, 0xFF5B3C9E, 0xFF7C58C8, 0xFFFFFFFF, 0xFFE6DBFA, 0xFFD2B8FF, 0x887C58C8, 0xCCD2B8FF, 0xFFE9DDFF, 0xFFFFFFFF),
			new EngineTheme(false, 0xFF9A5A1C, 0xFFD0812B, 0xFFFFFFFF, 0xFFFFE6C9, 0xFFFFCB8A, 0x88D0812B, 0xCCFFCB8A, 0xFFFFE3C2, 0xFFFFFFFF),
			new EngineTheme(false, 0xFF0B1626, 0xFF16304F, 0xFFFFFFFF, 0xFFB0BEC5, 0xFF5CB8FF, 0x6614253F, 0xAA2F9BFF, 0x995CB8FF, 0xFFFFFFFF),
			new EngineTheme(true, 0xFFE8E9EB, 0xFFFFFFFF, 0xFF222222, 0xFF666666, 0xFFFF6A00, 0xCCE4E5E7, 0xEEFF8A33, 0xFF9A9CA0, 0xFF222222),
	};

	private static SharedPreferences prefs(Context c) {
		return c.getSharedPreferences("engine_ui", Context.MODE_PRIVATE);
	}

	public static int id(Context c) {
		return Math.max(0, Math.min(ALL.length - 1, prefs(c).getInt("theme", SE)));
	}

	public static void setId(Context c, int id) {
		prefs(c).edit().putInt("theme", id).apply();
	}

	public static EngineTheme get(Context c) {
		return ALL[id(c)];
	}

	public static AlertDialog.Builder builder(Context c) {
		if (id(c) == SE) return new SeDialog(c);
		return new AlertDialog.Builder(c, get(c).light ? AlertDialog.THEME_DEVICE_DEFAULT_LIGHT : AlertDialog.THEME_DEVICE_DEFAULT_DARK);
	}
}
