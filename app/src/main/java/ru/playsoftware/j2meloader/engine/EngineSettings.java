package ru.playsoftware.j2meloader.engine;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

/** Per-game engine settings (stored in their own preferences file per game). */
public final class EngineSettings {
	public static final String[] SIZE_NAMES = {"128 x 128", "128 x 160", "176 x 208", "176 x 220", "240 x 320", "240 x 400",
			"320 x 240", "320 x 480", "360 x 640", "480 x 800"};
	public static final int[][] SIZES = {{128, 128}, {128, 160}, {176, 208}, {176, 220}, {240, 320}, {240, 400},
			{320, 240}, {320, 480}, {360, 640}, {480, 800}};
	public static final String[] SCALE_NAMES = {"Jaga rasio (fit)", "Regangkan (stretch)"};
	public static final int[] BUDGETS = {8, 14, 20, 30, 45, 70};
	public static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f, 4f};
	public static final String[] R3D_NAMES = {"100% (tajam)", "50% (ringan)", "33% (paling ringan)"};

	public int w = 240, h = 320, scale = 0, budget = 14, render3d = 1;
	public float speed = 1f;
	public String layout = "";
	private final SharedPreferences sp;

	public EngineSettings(Context c, String appPath) {
		sp = c.getSharedPreferences("engine_" + Integer.toHexString(String.valueOf(appPath).hashCode()), Context.MODE_PRIVATE);
		w = sp.getInt("w", 240); h = sp.getInt("h", 320); scale = sp.getInt("scale", 0);
		budget = sp.getInt("budget", 14); render3d = sp.getInt("r3d", 1); speed = sp.getFloat("speed", 1f);
		layout = sp.getString("layout", "");
	}

	public void save() {
		sp.edit().putInt("w", w).putInt("h", h).putInt("scale", scale).putInt("budget", budget)
				.putInt("r3d", render3d).putFloat("speed", speed).putString("layout", layout).apply();
	}

	private static int indexOf(int[] a, int v, int def) { for (int i = 0; i < a.length; i++) if (a[i] == v) return i; return def; }

	private static Spinner row(Context c, LinearLayout root, String label, String[] items, int sel) {
		TextView t = new TextView(c);
		t.setText(label);
		t.setPadding(0, 18, 0, 2);
		root.addView(t);
		Spinner s = new Spinner(c);
		s.setAdapter(new ArrayAdapter<>(c, android.R.layout.simple_spinner_dropdown_item, items));
		s.setSelection(sel);
		root.addView(s);
		return s;
	}

	public interface Done { void onDone(EngineSettings s, boolean sizeChanged); }

	/** Dialog used both before launch (positive = "Mulai") and in-game (positive = "Terapkan"). */
	public static void show(Context c, String appPath, String title, boolean beforeLaunch, Done done, Runnable onCancel) {
		EngineSettings s = new EngineSettings(c, appPath);
		LinearLayout root = new LinearLayout(c);
		root.setOrientation(LinearLayout.VERTICAL);
		root.setPadding(48, 16, 48, 0);
		int sizeIdx = 4;
		for (int i = 0; i < SIZES.length; i++) if (SIZES[i][0] == s.w && SIZES[i][1] == s.h) sizeIdx = i;
		Spinner size = row(c, root, beforeLaunch ? "Ukuran layar game" : "Ukuran layar game (game dimulai ulang bila diganti)", SIZE_NAMES, sizeIdx);
		Spinner scale = row(c, root, "Skala layar", SCALE_NAMES, s.scale % 2);
		String[] sp = new String[SPEEDS.length]; int spIdx = 2;
		for (int i = 0; i < SPEEDS.length; i++) { sp[i] = SPEEDS[i] + "x"; if (SPEEDS[i] == s.speed) spIdx = i; }
		Spinner speed = row(c, root, "Kecepatan game", sp, spIdx);
		String[] bd = new String[BUDGETS.length];
		for (int i = 0; i < BUDGETS.length; i++) bd[i] = BUDGETS[i] + " ms per frame" + (BUDGETS[i] == 14 ? " (normal)" : "");
		Spinner budget = row(c, root, "Jatah CPU interpreter (lebih besar = lebih cepat, lebih boros)", bd, indexOf(BUDGETS, s.budget, 1));
		Spinner r3d = row(c, root, "Resolusi 3D (untuk game 3D)", R3D_NAMES, Math.max(0, Math.min(2, s.render3d - 1)));
		EngineTheme.builder(c)
				.setTitle(title != null ? title : "Pengaturan engine")
				.setView(root)
				.setPositiveButton(beforeLaunch ? "Mulai" : "Terapkan", (d, wch) -> {
					int oldW = s.w, oldH = s.h;
					int si = size.getSelectedItemPosition();
					s.w = SIZES[si][0]; s.h = SIZES[si][1];
					s.scale = scale.getSelectedItemPosition();
					s.speed = SPEEDS[speed.getSelectedItemPosition()];
					s.budget = BUDGETS[budget.getSelectedItemPosition()];
					s.render3d = r3d.getSelectedItemPosition() + 1;
					s.save();
					done.onDone(s, oldW != s.w || oldH != s.h);
				})
				.setNegativeButton(android.R.string.cancel, (d, wch) -> { if (onCancel != null) onCancel.run(); })
				.setOnCancelListener(d -> { if (onCancel != null) onCancel.run(); })
				.show();
	}
}
