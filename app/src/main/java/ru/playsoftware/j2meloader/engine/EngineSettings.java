package ru.playsoftware.j2meloader.engine;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.text.InputType;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.view.ViewGroup;
import android.widget.Spinner;
import android.widget.TextView;

/** Per-game engine settings (stored in their own preferences file per game). */
public final class EngineSettings {
	public static final String[] SIZE_NAMES = {"128 x 128", "128 x 160", "176 x 208", "176 x 220", "240 x 320", "240 x 400",
			"320 x 240", "320 x 480", "360 x 640", "480 x 800"};
	public static final int[][] SIZES = {{128, 128}, {128, 160}, {176, 208}, {176, 220}, {240, 320}, {240, 400},
			{320, 240}, {320, 480}, {360, 640}, {480, 800}};
	public static final String[] SCALE_NAMES = {"Jaga rasio (fit)", "Regangkan (isi layar)", "Isi layar tanpa gepeng (tepi dipotong)"};
	public static final int[] BUDGETS = {8, 14, 20, 30, 45, 70};
	public static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f, 4f};
	public static final String[] REWIND_NAMES = {"Mati (lebih ringan)", "Aktif"};
	public static final String[] CPU_NAMES = {"Normal", "Tinggi (prioritas thread + render terpisah)", "Maks (tinggi + lewati sebagian frame tampilan)"};
	public static final String[] HD_NAMES = {"1x (asli)", "2x (HD)", "3x (HD, berat)"};
	public static final String[] SKIN_NAMES = {"Mati (hitam polos)", "Gambar game, buram (otomatis)", "Gambar game, tajam (otomatis)"};
	public static final String[] FIT_NAMES = {"Mati", "Otomatis (disarankan)", "Selalu rapatkan"};
	public static final String[] KEYMODE_NAMES = {"Standar (Nokia / Sony Ericsson / Samsung)", "Motorola (soft -21/-22, fire -20)", "Siemens (soft -1/-4, panah -59..-62)", "Sharp / LG lama (soft -21/-22, fire -5)", "WTK / emulator (soft -6/-7, clear -8)"};
	public static final String[] ORIENT_NAMES = {"Otomatis (ikut sensor)", "Selalu potret", "Selalu landscape"};
	public static final String[] KP_NAMES = {"Otomatis (sembunyi bila game layar sentuh / layar besar)", "Selalu tampil", "Selalu sembunyi (layar penuh)"};
	public static final String[] R3D_NAMES = {"Otomatis (disarankan)", "100% (tajam)", "50% (ringan)", "33% (paling ringan)"};

	public int w = 240, h = 320, scale = 0, budget = 0, render3d = 0, textFit = 1, skin = 1, skinBtn = 1, hd = 1, rewind = 1, cpu = 1, keypad = 0, scaleL = 0, orient = 0, keyMode = 0;   // budget 0 = automatic
	public float speed = 1f;
	public String layout = "", props = "", skinImg = "";
	public int[] skinP = GameSkin.DEFAULTS.clone();   // x, y, zoom, opacity, blur, padding l/t/r/b
	public boolean shaderOn = true, textCapture = true, textApply = true, textAsk = true, textKeepSize = false;
	public String shader = ru.playsoftware.j2meloader.engine.gl.ShaderLibrary.DEFAULT, shaderParams = "";
	private final SharedPreferences sp, gp;   // gp: preferences shared by all games
	public boolean skinGlobal = true, screenGlobal = false;

	public EngineSettings(Context c, String appPath) {
		sp = c.getSharedPreferences("engine_" + Integer.toHexString(String.valueOf(appPath).hashCode()), Context.MODE_PRIVATE);
		gp = c.getSharedPreferences("engine_global", Context.MODE_PRIVATE);
		w = sp.getInt("w", 240); h = sp.getInt("h", 320); scale = sp.getInt("scale", 0); scaleL = sp.getInt("scaleL", scale); orient = sp.getInt("orient", 0); keyMode = sp.getInt("kmode", 0);
		budget = sp.getInt("budget", 0); rewind = sp.getInt("rewind", 1); cpu = sp.getInt("cpu", 1); keypad = sp.getInt("kp", 0); render3d = sp.getInt("r3d", 0); textFit = sp.getInt("tfit", 1); skin = sp.getInt("skin", 1); skinBtn = sp.getInt("skinBtn", 1);
		screenGlobal = gp.getBoolean("screenGlobal", false);
		if (screenGlobal && gp.contains("sc_scale")) {   // screen settings shared by all games (the size stays per game)
			scale = gp.getInt("sc_scale", scale); scaleL = gp.getInt("sc_scaleL", scaleL); orient = gp.getInt("sc_orient", orient); keypad = gp.getInt("sc_kp", keypad);
		}
		skinGlobal = gp.getBoolean("skinGlobal", true);
		SharedPreferences sk = skinGlobal && gp.contains("skin") ? gp : sp;   // the first game to save in global mode defines the shared values
		skin = sk.getInt("skin", skin); skinBtn = sk.getInt("skinBtn", skinBtn);
		for (int i = 0; i < skinP.length; i++) skinP[i] = sk.getInt("skinP" + i, GameSkin.DEFAULTS[i]); skinImg = sp.getString("skinImg", ""); hd = sp.getInt("hd", 1); speed = sp.getFloat("speed", 1f);
		layout = sp.getString("layout", ""); props = sp.getString("props", "");
		textCapture = sp.getBoolean("txCap", true); textApply = sp.getBoolean("txApply", true); textAsk = sp.getBoolean("txAsk", true); textKeepSize = sp.getBoolean("txKeep", false);
		shaderOn = sp.getBoolean("shOn", true); shader = sp.getString("shader", ru.playsoftware.j2meloader.engine.gl.ShaderLibrary.DEFAULT); shaderParams = sp.getString("shParams", "");
	}

	public void save() {
		SharedPreferences.Editor ge = gp.edit().putBoolean("skinGlobal", skinGlobal).putBoolean("screenGlobal", screenGlobal);
		if (screenGlobal) ge.putInt("sc_scale", scale).putInt("sc_scaleL", scaleL).putInt("sc_orient", orient).putInt("sc_kp", keypad);
		if (skinGlobal) {
			ge.putInt("skin", skin).putInt("skinBtn", skinBtn);
			for (int i = 0; i < skinP.length; i++) ge.putInt("skinP" + i, skinP[i]);
		}
		ge.apply();
		sp.edit().putInt("w", w).putInt("h", h).putInt("scale", scale).putInt("scaleL", scaleL).putInt("orient", orient).putInt("kmode", keyMode).putInt("budget", budget)
				.putInt("r3d", render3d).putInt("tfit", textFit).putInt("skin", skin).putInt("skinBtn", skinBtn).putInt("skinP0", skinP[0]).putInt("skinP1", skinP[1]).putInt("skinP2", skinP[2]).putInt("skinP3", skinP[3]).putInt("skinP4", skinP[4]).putInt("skinP5", skinP[5]).putInt("skinP6", skinP[6]).putInt("skinP7", skinP[7]).putInt("skinP8", skinP[8]).putInt("skinP9", skinP[9]).putInt("skinP10", skinP[10]).putInt("skinP11", skinP[11]).putInt("skinP12", skinP[12]).putString("skinImg", skinImg).putInt("hd", hd).putInt("rewind", rewind).putInt("cpu", cpu).putInt("kp", keypad).putFloat("speed", speed).putString("layout", layout).putString("props", props)
				.putBoolean("txCap", textCapture).putBoolean("txApply", textApply).putBoolean("txAsk", textAsk).putBoolean("txKeep", textKeepSize).putBoolean("shOn", shaderOn).putString("shader", shader).putString("shParams", shaderParams).apply();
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
		// the size can also be typed: the fields follow the list, and a valid value typed here wins over the list
		LinearLayout sizeRow = new LinearLayout(c);
		sizeRow.setOrientation(LinearLayout.HORIZONTAL);
		final EditText wEdit = new EditText(c), hEdit = new EditText(c);
		wEdit.setInputType(InputType.TYPE_CLASS_NUMBER); hEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
		wEdit.setHint("lebar"); hEdit.setHint("tinggi");
		wEdit.setText(String.valueOf(s.w)); hEdit.setText(String.valueOf(s.h));
		TextView by = new TextView(c);
		by.setText("  x  ");
		sizeRow.addView(wEdit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
		sizeRow.addView(by);
		sizeRow.addView(hEdit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
		TextView customLbl = new TextView(c);
		customLbl.setText("Atau ketik ukuran sendiri (lebar x tinggi, 16 - 2048)");
		customLbl.setPadding(0, 8, 0, 0);
		root.addView(customLbl);
		root.addView(sizeRow);
		size.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
			@Override public void onItemSelected(android.widget.AdapterView<?> p, View v, int pos, long id) {
				if (SIZES[pos][0] != s.w || SIZES[pos][1] != s.h || !wEdit.getText().toString().equals(String.valueOf(SIZES[pos][0]))) {
					wEdit.setText(String.valueOf(SIZES[pos][0])); hEdit.setText(String.valueOf(SIZES[pos][1]));
				}
			}
			@Override public void onNothingSelected(android.widget.AdapterView<?> p) { }
		});
		Spinner scale = row(c, root, "Skala layar - mode potret", SCALE_NAMES, Math.max(0, Math.min(2, s.scale)));
		Spinner scaleL = row(c, root, "Skala layar - mode landscape", SCALE_NAMES, Math.max(0, Math.min(2, s.scaleL)));
		Spinner orient = row(c, root, "Orientasi layar", ORIENT_NAMES, Math.max(0, Math.min(2, s.orient)));
		Spinner keyModeSp = row(c, root, "Profil kode tombol (untuk game dari merek HP lain)", KEYMODE_NAMES, Math.max(0, Math.min(KEYMODE_NAMES.length - 1, s.keyMode)));
		Spinner screenGl = row(c, root, "Skala, orientasi & tombol layar sentuh berlaku untuk", new String[]{"Game ini saja", "Semua game"}, s.screenGlobal ? 1 : 0);
		String[] sp = new String[SPEEDS.length]; int spIdx = 2;
		for (int i = 0; i < SPEEDS.length; i++) { sp[i] = SPEEDS[i] + "x"; if (SPEEDS[i] == s.speed) spIdx = i; }
		Spinner speed = row(c, root, "Kecepatan game", sp, spIdx);
		String[] bd = new String[BUDGETS.length + 1];
		bd[0] = "Otomatis (menyesuaikan game)";
		for (int i = 0; i < BUDGETS.length; i++) bd[i + 1] = BUDGETS[i] + " ms per frame" + (BUDGETS[i] == 14 ? " (normal)" : "");
		Spinner budget = row(c, root, "Jatah CPU interpreter (lebih besar = lebih cepat, lebih boros)", bd, s.budget == 0 ? 0 : indexOf(BUDGETS, s.budget, 1) + 1);
		Spinner cpu = row(c, root, "Optimasi CPU (selain interpreter)", CPU_NAMES, Math.max(0, Math.min(2, s.cpu)));
		Spinner kpSp = row(c, root, "Keypad virtual (D-pad, tombol, angka)", KP_NAMES, Math.max(0, Math.min(2, s.keypad)));
		Spinner rewind = row(c, root, "Rewind (mundur waktu)", REWIND_NAMES, s.rewind == 0 ? 0 : 1);
		Spinner hdSp = row(c, root, "Resolusi grafis HD (2D + 3D dirender lebih besar; berlaku setelah game dimulai ulang)", HD_NAMES, Math.max(0, Math.min(2, s.hd - 1)));
		final int oldHd = s.hd;
		Spinner r3d = row(c, root, "Resolusi 3D (untuk game 3D)", R3D_NAMES, Math.max(0, Math.min(3, s.render3d)));
		Spinner fitSp = row(c, root, "Rapatkan spasi teks (game yang menggambar huruf per kotak lebar, mis. game China: \"A k u\" jadi \"Aku\"; berlaku setelah game dimulai ulang)", FIT_NAMES, Math.max(0, Math.min(2, s.textFit)));
		Spinner skinGl = row(c, root, "Pengaturan latar gambar berlaku untuk", new String[] {"Semua game (global)", "Game ini saja"}, s.skinGlobal ? 0 : 1);
		Spinner skinSp = row(c, root, "Latar gambar per game (diambil dari gambar di dalam game itu sendiri; di belakang layar dan tombol)", SKIN_NAMES, Math.max(0, Math.min(2, s.skin)));
		Spinner skinBtnSp = row(c, root, "Tombol bergambar (isi tombol memakai gambar game)", new String[] {"Mati (warna tema)", "Aktif"}, Math.max(0, Math.min(1, s.skinBtn)));
		TextView shl = new TextView(c);
		shl.setText("Shader (anti-aliasing, CRT, dll.)");
		shl.setPadding(0, 18, 0, 2);
		root.addView(shl);
		Button shBtn = new Button(c);
		shBtn.setAllCaps(false);
		Runnable shLabel = () -> shBtn.setText(!s.shaderOn ? "Shader: mati  \u25B8 atur" : "Shader: " + ru.playsoftware.j2meloader.engine.gl.ShaderLibrary.parse(s.shader).size() + " pass-set (" + (ru.playsoftware.j2meloader.engine.gl.ShaderLibrary.parse(s.shader).isEmpty() ? "kosong" : ru.playsoftware.j2meloader.engine.gl.ShaderLibrary.nameOf(c, ru.playsoftware.j2meloader.engine.gl.ShaderLibrary.parse(s.shader).get(0))) + ") \u25B8 atur");
		shLabel.run();
		shBtn.setOnClickListener(v -> ru.playsoftware.j2meloader.engine.gl.ShaderDialog.show(c, s));
		root.addView(shBtn);
		TextView txl = new TextView(c);
		txl.setText("Teks game (dump & terjemahan)");
		txl.setPadding(0, 18, 0, 2);
		root.addView(txl);
		android.widget.CheckBox txCap = new android.widget.CheckBox(c);
		txCap.setText("Dump teks otomatis saat game berjalan");
		txCap.setChecked(s.textCapture);
		root.addView(txCap);
		android.widget.CheckBox txApply = new android.widget.CheckBox(c);
		txApply.setText("Pakai terjemahan saat game berjalan");
		txApply.setChecked(s.textApply);
		root.addView(txApply);
		android.widget.CheckBox txAsk = new android.widget.CheckBox(c);
		txAsk.setText("Tanya buat JAR baru saat memulai game bila teks diubah");
		txAsk.setChecked(s.textAsk);
		root.addView(txAsk);
		android.widget.CheckBox txKeep = new android.widget.CheckBox(c);
		txKeep.setText("Tabel teks: pertahankan panjang asli (aman; terjemahan lebih panjang dilewati, lebih pendek diberi spasi)");
		txKeep.setChecked(s.textKeepSize);
		root.addView(txKeep);
		Button txBtn = new Button(c);
		txBtn.setAllCaps(false);
		txBtn.setText("Buka editor teks \u25B8");
		txBtn.setOnClickListener(v -> ru.playsoftware.j2meloader.engine.text.TextEditorActivity.start(c, appPath, title));
		root.addView(txBtn);
		TextView pl = new TextView(c);
		pl.setText("Properti JAD tambahan (untuk game yang butuh atribut dari file .jad; satu per baris: kunci: nilai; berlaku saat game dimulai)");
		pl.setPadding(0, 18, 0, 2);
		root.addView(pl);
		EditText propsEdit = new EditText(c);
		propsEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
		propsEdit.setMinLines(2);
		propsEdit.setHint("mis. gmg-enabled: false");
		propsEdit.setText(s.props);
		root.addView(propsEdit);
		android.widget.ScrollView sv = new android.widget.ScrollView(c);
		sv.addView(root);
		EngineTheme.builder(c)
				.setTitle(title != null ? title : "Pengaturan engine")
				.setView(sv)
				.setPositiveButton(beforeLaunch ? "Mulai" : "Terapkan", (d, wch) -> {
					int oldW = s.w, oldH = s.h;
					int si = size.getSelectedItemPosition();
					s.w = SIZES[si][0]; s.h = SIZES[si][1];
					try {
						int tw = Integer.parseInt(wEdit.getText().toString().trim()), th = Integer.parseInt(hEdit.getText().toString().trim());
						if (tw >= 16 && tw <= 2048 && th >= 16 && th <= 2048) { s.w = tw; s.h = th; }
					} catch (NumberFormatException ignored) { }
					s.scale = scale.getSelectedItemPosition();
					s.scaleL = scaleL.getSelectedItemPosition();
					s.orient = orient.getSelectedItemPosition();
					s.keyMode = keyModeSp.getSelectedItemPosition();
					s.screenGlobal = screenGl.getSelectedItemPosition() == 1;
					s.speed = SPEEDS[speed.getSelectedItemPosition()];
					int bi = budget.getSelectedItemPosition();
					s.budget = bi == 0 ? 0 : BUDGETS[bi - 1];
					s.cpu = cpu.getSelectedItemPosition();
					s.keypad = kpSp.getSelectedItemPosition();
					s.rewind = rewind.getSelectedItemPosition();
					s.render3d = r3d.getSelectedItemPosition();
					s.textFit = fitSp.getSelectedItemPosition();
					s.skinGlobal = skinGl.getSelectedItemPosition() == 0;
					s.skin = skinSp.getSelectedItemPosition();
					s.skinBtn = skinBtnSp.getSelectedItemPosition();
					s.hd = hdSp.getSelectedItemPosition() + 1;
					s.props = propsEdit.getText().toString();
					s.textCapture = txCap.isChecked(); s.textApply = txApply.isChecked(); s.textAsk = txAsk.isChecked(); s.textKeepSize = txKeep.isChecked();
					s.save();
					done.onDone(s, oldW != s.w || oldH != s.h || oldHd != s.hd);
				})
				.setNegativeButton(android.R.string.cancel, (d, wch) -> { if (onCancel != null) onCancel.run(); })
				.setOnCancelListener(d -> { if (onCancel != null) onCancel.run(); })
				.show();
	}
}
