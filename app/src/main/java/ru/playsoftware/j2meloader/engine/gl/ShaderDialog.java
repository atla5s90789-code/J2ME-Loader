package ru.playsoftware.j2meloader.engine.gl;

import android.app.AlertDialog;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import ru.playsoftware.j2meloader.engine.EngineSettings;
import ru.playsoftware.j2meloader.engine.EngineTheme;

/** Manage the shader chain of a game: on/off, order, adding bundled / imported presets and editing parameters. */
public final class ShaderDialog {
	private ShaderDialog() { }

	private static Button btn(Context c, String t, View.OnClickListener l) {
		Button b = new Button(c);
		b.setText(t);
		b.setAllCaps(false);
		b.setOnClickListener(l);
		return b;
	}

	public static void show(Context c, EngineSettings s) {
		final List<String> chain = ShaderLibrary.parse(s.shader);
		LinearLayout root = new LinearLayout(c);
		root.setOrientation(LinearLayout.VERTICAL);
		root.setPadding(36, 12, 36, 0);

		CheckBox on = new CheckBox(c);
		on.setText("Aktifkan shader");
		on.setChecked(s.shaderOn);
		on.setOnCheckedChangeListener((v, b) -> s.shaderOn = b);
		root.addView(on);
		TextView info = new TextView(c);
		info.setTextSize(12);
		info.setText("Shader dijalankan berurutan (kombo): hasil shader pertama menjadi masukan shader berikutnya. "
				+ "Mendukung preset RetroArch .slangp / .glslp, shader .slang / .glsl, dan .zip berisi folder shader.");
		root.addView(info);
		final LinearLayout listBox = new LinearLayout(c);
		listBox.setOrientation(LinearLayout.VERTICAL);
		root.addView(listBox);
		final Runnable[] refresh = new Runnable[1];
		refresh[0] = () -> {
			listBox.removeAllViews();
			if (chain.isEmpty()) {
				TextView e = new TextView(c);
				e.setText("\nBelum ada shader. Tambahkan dari daftar bawaan atau impor sendiri.");
				listBox.addView(e);
			}
			for (int i = 0; i < chain.size(); i++) {
				final int idx = i;
				LinearLayout row = new LinearLayout(c);
				row.setOrientation(LinearLayout.HORIZONTAL);
				row.setGravity(android.view.Gravity.CENTER_VERTICAL);
				TextView n = new TextView(c);
				n.setText((i + 1) + ". " + ShaderLibrary.nameOf(c, chain.get(i)));
				n.setTextSize(15);
				row.addView(n, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
				row.addView(btn(c, "▲", v -> { if (idx > 0) { chain.add(idx - 1, chain.remove(idx)); refresh[0].run(); } }));
				row.addView(btn(c, "▼", v -> { if (idx < chain.size() - 1) { chain.add(idx + 1, chain.remove(idx)); refresh[0].run(); } }));
				row.addView(btn(c, "✕", v -> { chain.remove(idx); refresh[0].run(); }));
				listBox.addView(row);
			}
			s.shader = ShaderLibrary.join(chain);
		};
		refresh[0].run();

		root.addView(btn(c, "+ Tambah shader", v -> pickEntry(c, chain, refresh[0])));
		root.addView(btn(c, "+ Impor dari berkas…", v -> ShaderPickerActivity.start(c, (paths, err) -> {
			if (err != null) { Toast.makeText(c, "Impor gagal: " + err, Toast.LENGTH_LONG).show(); return; }
			if (paths.isEmpty()) { Toast.makeText(c, "Tidak ada shader (.slangp/.glslp/.slang/.glsl) yang ditemukan", Toast.LENGTH_LONG).show(); return; }
			Toast.makeText(c, paths.size() + " shader diimpor", Toast.LENGTH_SHORT).show();
			try { pickEntry(c, chain, refresh[0]); } catch (Throwable ignored) { }
		})));
		root.addView(btn(c, "Parameter shader…", v -> editParams(c, s, chain)));
		root.addView(btn(c, "Atur ulang ke SMAA", v -> {
			chain.clear();
			chain.add(ShaderLibrary.DEFAULT);
			s.shaderParams = "";
			s.shaderOn = true;
			on.setChecked(true);
			refresh[0].run();
		}));

		ScrollView sv = new ScrollView(c);
		sv.addView(root);
		EngineTheme.builder(c)
				.setTitle("Shader")
				.setView(sv)
				.setPositiveButton("Selesai", null)
				.show();
	}

	private static void pickEntry(Context c, List<String> chain, Runnable refresh) {
		final List<ShaderLibrary.Entry> all = new ArrayList<>(ShaderLibrary.bundled(c));
		all.addAll(ShaderLibrary.imported(c));
		String[] names = new String[all.size()];
		for (int i = 0; i < names.length; i++) names[i] = (all.get(i).bundled ? "" : "[impor] ") + all.get(i).name;
		EngineTheme.builder(c)
				.setTitle("Pilih shader")
				.setItems(names, (d, which) -> { chain.add(all.get(which).path); refresh.run(); })
				.setNegativeButton(android.R.string.cancel, null)
				.show();
	}

	private static void editParams(Context c, EngineSettings s, List<String> chain) {
		if (chain.isEmpty()) { Toast.makeText(c, "Tambahkan shader dulu", Toast.LENGTH_SHORT).show(); return; }
		Toast.makeText(c, "Memuat shader…", Toast.LENGTH_SHORT).show();
		final Handler ui = new Handler(Looper.getMainLooper());
		new Thread(() -> {
			try {
				SlangNative.init();
				final ShaderChain sc = ShaderChain.build(new AndroidShaderFs(c), chain, null);
				ui.post(() -> {
					try { showParams(c, s, sc); } catch (Throwable ignored) { }
				});
			} catch (Throwable t) {
				ui.post(() -> Toast.makeText(c, "Gagal memuat shader: " + t.getMessage(), Toast.LENGTH_LONG).show());
			}
		}, "ShaderParams").start();
	}

	private static void showParams(Context c, EngineSettings s, ShaderChain sc) {
		final Map<String, Float> over = ShaderLibrary.parseParams(s.shaderParams);
		LinearLayout root = new LinearLayout(c);
		root.setOrientation(LinearLayout.VERTICAL);
		root.setPadding(36, 12, 36, 0);
		if (sc.paramMeta.isEmpty()) {
			TextView t = new TextView(c);
			t.setText("Shader ini tidak punya parameter.");
			root.addView(t);
		}
		for (final ShaderSource.Param p : sc.paramMeta.values()) {
			float cur = over.containsKey(p.name) ? over.get(p.name) : sc.params.get(p.name);
			final float step = p.step > 0 ? p.step : Math.max((p.max - p.min) / 100f, 0.0001f);
			final int steps = Math.max(1, Math.min(2000, Math.round((p.max - p.min) / step)));
			TextView label = new TextView(c);
			label.setPadding(0, 16, 0, 0);
			root.addView(label);
			SeekBar sb = new SeekBar(c);
			sb.setMax(steps);
			sb.setProgress(Math.max(0, Math.min(steps, Math.round((cur - p.min) / step))));
			final Runnable upd = () -> {
				float v = p.min + sb.getProgress() * step;
				label.setText(p.desc + ": " + (Math.abs(v - Math.round(v)) < 1e-4 ? String.valueOf(Math.round(v)) : String.format(java.util.Locale.US, "%.3f", v)));
			};
			upd.run();
			sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
				@Override public void onProgressChanged(SeekBar b, int pr, boolean fromUser) {
					upd.run();
					if (fromUser) over.put(p.name, p.min + pr * step);
				}
				@Override public void onStartTrackingTouch(SeekBar b) { }
				@Override public void onStopTrackingTouch(SeekBar b) { }
			});
			root.addView(sb);
		}
		ScrollView sv = new ScrollView(c);
		sv.addView(root);
		EngineTheme.builder(c)
				.setTitle("Parameter shader")
				.setView(sv)
				.setPositiveButton("Simpan", (d, w) -> s.shaderParams = ShaderLibrary.formatParams(over))
				.setNeutralButton("Reset", (d, w) -> s.shaderParams = "")
				.setNegativeButton(android.R.string.cancel, null)
				.show();
	}
}
