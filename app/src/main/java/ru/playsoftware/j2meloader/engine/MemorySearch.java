package ru.playsoftware.j2meloader.engine;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Cheat-style memory search over the engine's memory (scores, lives, ...): scan for a value, play a bit,
 * narrow down (changed / unchanged / increased / decreased / exact), then edit or freeze an address.
 * The search state lives in the engine, so the dialog can be closed and reopened between scans.
 */
public final class MemorySearch {
	public interface Handle { long get(); }

	private static final int MAX_SHOWN = 80;
	private static final int[] SIZES = {4, 2, 1};
	private static final String[] SIZE_NAMES = {"4 byte (int)", "2 byte (short)", "1 byte"};

	private final Activity a;
	private final EngineTheme th;
	private final ConcurrentLinkedQueue<Runnable> engine;
	private final Handle handle;
	private final Runnable onClose;
	private final String appPath;
	private EditText value;
	private Spinner size;
	private TextView status;
	private LinearLayout list;
	// the scan itself lives in the engine, so remember it across dialog reopenings
	private static long sHandle;
	private static int sSize = 4;
	private static boolean sScanned;

	private MemorySearch(Activity a, String appPath, ConcurrentLinkedQueue<Runnable> engine, Handle handle, Runnable onClose) {
		this.appPath = appPath; this.a = a; this.th = EngineTheme.get(a); this.engine = engine; this.handle = handle; this.onClose = onClose;
	}

	public static void show(Activity a, String appPath, ConcurrentLinkedQueue<Runnable> engineTasks, Handle handle, Runnable onClose) {
		new MemorySearch(a, appPath, engineTasks, handle, onClose).build();
	}

	// ---- saved cheat list (per game, survives closing the game) ----
	private static final class Cheat {
		String name; int addr, size, val; boolean on;
	}

	private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("engine_cheats", Context.MODE_PRIVATE); }

	private static java.util.List<Cheat> loadCheats(Context c, String key) {
		java.util.ArrayList<Cheat> out = new java.util.ArrayList<>();
		try {
			JSONArray arr = new JSONArray(prefs(c).getString(key, "[]"));
			for (int i = 0; i < arr.length(); i++) {
				JSONObject o = arr.getJSONObject(i);
				Cheat ch = new Cheat();
				ch.name = o.optString("n", ""); ch.addr = o.optInt("a"); ch.size = o.optInt("s", 4);
				ch.val = o.optInt("v"); ch.on = o.optBoolean("f");
				out.add(ch);
			}
		} catch (Exception ignored) { }
		return out;
	}

	private static void saveCheats(Context c, String key, java.util.List<Cheat> list) {
		try {
			JSONArray arr = new JSONArray();
			for (Cheat ch : list) {
				JSONObject o = new JSONObject();
				o.put("n", ch.name); o.put("a", ch.addr); o.put("s", ch.size); o.put("v", ch.val); o.put("f", ch.on);
				arr.put(o);
			}
			prefs(c).edit().putString(key, arr.toString()).apply();
		} catch (Exception ignored) { }
	}

	/** Re-applies (freezes) every cheat that was left switched on. Call on the engine thread. */
	public static int applySaved(Context c, String appPath, long handle) {
		int n = 0;
		for (Cheat ch : loadCheats(c, appPath)) {
			if (!ch.on) continue;
			NativeEngine.nMemSet(handle, ch.addr, ch.size, ch.val);
			NativeEngine.nMemFreeze(handle, ch.addr, ch.size, ch.val, true);
			n++;
		}
		return n;
	}

	public static boolean hasActiveSaved(Context c, String appPath) {
		for (Cheat ch : loadCheats(c, appPath)) if (ch.on) return true;
		return false;
	}

	private Button btn(String t, View.OnClickListener l) {
		Button b = new Button(a);
		b.setText(t);
		b.setAllCaps(false);
		b.setOnClickListener(l);
		return b;
	}

	private int parseValue() {
		String s = value.getText().toString().trim();
		try { return Integer.parseInt(s); } catch (NumberFormatException e) { return Integer.MIN_VALUE; }
	}

	private void build() {
		LinearLayout root = new LinearLayout(a);
		root.setOrientation(LinearLayout.VERTICAL);
		root.setPadding(32, 16, 32, 0);
		TextView hint = new TextView(a);
		hint.setText("1) Isi nilai yang terlihat di game (mis. skor/nyawa), tekan Scan baru.\n2) Main sebentar sampai nilainya berubah, buka lagi, isi nilai baru lalu Scan lanjut.\n3) Ketuk alamat hasil untuk ubah nilai atau kunci (freeze).");
		hint.setTextSize(12);
		root.addView(hint);
		value = new EditText(a);
		value.setHint("Nilai (angka)");
		value.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
		root.addView(value);
		size = new Spinner(a);
		size.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item, SIZE_NAMES));
		for (int i = 0; i < SIZES.length; i++) if (SIZES[i] == sSize) size.setSelection(i);
		root.addView(size);
		LinearLayout r1 = new LinearLayout(a);
		r1.addView(btn("Scan baru", v -> first(false)), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
		r1.addView(btn("Scan baru (nilai tidak diketahui)", v -> first(true)), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
		root.addView(r1);
		String[] names = {"Sama dgn nilai", "Berubah", "Tidak berubah", "Bertambah", "Berkurang"};
		LinearLayout r2 = new LinearLayout(a), r3 = new LinearLayout(a);
		for (int i = 0; i < names.length; i++) {
			final int mode = i;
			(i < 2 ? r2 : r3).addView(btn(names[i], v -> next(mode)), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
		}
		root.addView(r2);
		root.addView(r3);
		root.addView(btn("Daftar cheat tersimpan (" + loadCheats(a, appPath).size() + ")", v -> showCheatList()));
		status = new TextView(a);
		status.setPadding(0, 12, 0, 8);
		status.setText("Belum ada scan");
		root.addView(status);
		list = new LinearLayout(a);
		list.setOrientation(LinearLayout.VERTICAL);
		root.addView(list);
		ScrollView sv = new ScrollView(a);
		sv.addView(root);
		new AlertDialog.Builder(a, th.light ? AlertDialog.THEME_DEVICE_DEFAULT_LIGHT : AlertDialog.THEME_DEVICE_DEFAULT_DARK)
				.setTitle("Pencarian memori")
				.setView(sv)
				.setPositiveButton("Tutup", null)
				.setOnDismissListener(d -> { if (onClose != null) onClose.run(); })
				.show();
		refresh(-1);
	}

	private void first(boolean unknown) {
		final int sz = SIZES[size.getSelectedItemPosition()];
		final int v = unknown ? 0 : parseValue();
		if (!unknown && v == Integer.MIN_VALUE) { Toast.makeText(a, "Isi nilai dulu", Toast.LENGTH_SHORT).show(); return; }
		status.setText("Memindai...");
		engine.add(() -> {
			long h = handle.get();
			if (h == 0) return;
			int n = NativeEngine.nMemFirst(h, sz, unknown, v);
			sSize = sz; sScanned = true;
			show(n);
		});
	}

	private void next(int mode) {
		if (!sScanned) { Toast.makeText(a, "Lakukan Scan baru dulu", Toast.LENGTH_SHORT).show(); return; }
		final int v = parseValue();
		if (mode == 0 && v == Integer.MIN_VALUE) { Toast.makeText(a, "Isi nilai dulu", Toast.LENGTH_SHORT).show(); return; }
		status.setText("Memindai...");
		engine.add(() -> {
			long h = handle.get();
			if (h == 0) return;
			show(NativeEngine.nMemNext(h, mode, v));
		});
	}

	private void refresh(int count) {
		if (count < 0) {
			engine.add(() -> {
				long h = handle.get();
				if (h == 0) return;
				if (h != sHandle) { sHandle = h; sScanned = false; }
				else if (!sScanned) { int[] r = NativeEngine.nMemGet(h, 1); if (r != null && r.length > 0) sScanned = true; }
				show(-1);
			});
		}
	}

	/** Runs on the engine thread: fetch results, then post to the UI. */
	private void show(int count) {
		long h = handle.get();
		final int[] res = h != 0 ? NativeEngine.nMemGet(h, MAX_SHOWN) : null;
		final int frozen = h != 0 ? NativeEngine.nMemFrozen(h) : 0;
		a.runOnUiThread(() -> {
			list.removeAllViews();
			int n = res == null ? 0 : res.length / 2;
			if (count >= 0) status.setText("Hasil: " + count + (count > MAX_SHOWN ? " (menampilkan " + MAX_SHOWN + " pertama; persempit dengan scan lanjut)" : "") + (frozen > 0 ? "  |  terkunci: " + frozen : ""));
			else status.setText(n > 0 ? "Hasil terbaru (" + n + " ditampilkan)" + (frozen > 0 ? "  |  terkunci: " + frozen : "") : (frozen > 0 ? "Terkunci: " + frozen : "Belum ada scan"));
			for (int i = 0; i < n; i++) {
				final int addr = res[i * 2], val = res[i * 2 + 1];
				Button b = btn(String.format("0x%06X  =  %d", addr, val), v -> edit(addr, val));
				b.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
				list.addView(b);
			}
		});
	}

	private void edit(int addr, int val) {
		LinearLayout box = new LinearLayout(a);
		box.setOrientation(LinearLayout.VERTICAL);
		box.setPadding(32, 8, 32, 0);
		EditText e = new EditText(a);
		e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
		e.setText(String.valueOf(val));
		box.addView(e);
		box.addView(btn("Simpan ke daftar cheat", v -> {
			int nv;
			try { nv = Integer.parseInt(e.getText().toString().trim()); } catch (NumberFormatException ex) { nv = val; }
			askName(addr, nv);
		}));
		new AlertDialog.Builder(a, th.light ? AlertDialog.THEME_DEVICE_DEFAULT_LIGHT : AlertDialog.THEME_DEVICE_DEFAULT_DARK)
				.setTitle(String.format("Alamat 0x%06X", addr))
				.setView(box)
				.setPositiveButton("Ubah", (d, w) -> apply(addr, e, false))
				.setNeutralButton("Ubah + kunci", (d, w) -> apply(addr, e, true))
				.setNegativeButton("Lepas kunci", (d, w) -> engine.add(() -> {
					long h = handle.get();
					if (h != 0) { NativeEngine.nMemFreeze(h, addr, sSize, 0, false); show(-1 + 0); }
				}))
				.show();
	}

	private void askName(int addr, int val) {
		EditText n = new EditText(a);
		n.setHint("Nama cheat (mis. Nyawa)");
		new AlertDialog.Builder(a, th.light ? AlertDialog.THEME_DEVICE_DEFAULT_LIGHT : AlertDialog.THEME_DEVICE_DEFAULT_DARK)
				.setTitle("Simpan ke daftar")
				.setView(n)
				.setPositiveButton("Simpan", (d, w) -> {
					java.util.List<Cheat> l = loadCheats(a, appPath);
					Cheat ch = null;
					for (Cheat c : l) if (c.addr == addr && c.size == sSize) ch = c;
					if (ch == null) { ch = new Cheat(); l.add(ch); }
					String nm = n.getText().toString().trim();
					ch.name = nm.isEmpty() ? String.format("Cheat 0x%06X", addr) : nm;
					ch.addr = addr; ch.size = sSize; ch.val = val; ch.on = false;
					saveCheats(a, appPath, l);
					Toast.makeText(a, "Tersimpan di daftar cheat", Toast.LENGTH_SHORT).show();
				})
				.setNegativeButton("Batal", null)
				.show();
	}

	private void showCheatList() {
		final java.util.List<Cheat> l = loadCheats(a, appPath);
		LinearLayout box = new LinearLayout(a);
		box.setOrientation(LinearLayout.VERTICAL);
		box.setPadding(24, 8, 24, 0);
		if (l.isEmpty()) {
			TextView t = new TextView(a);
			t.setText("Daftar kosong. Cari alamat, ketuk hasilnya, lalu pilih \"Simpan ke daftar cheat\".");
			box.addView(t);
		}
		TextView note = new TextView(a);
		note.setTextSize(11);
		note.setText("Cheat yang dicentang otomatis aktif (terkunci) setiap game dibuka. Alamat bisa bergeser jika game mengalokasikan memori berbeda; jika cheat tidak bekerja, cari ulang lalu simpan lagi.");
		box.addView(note);
		for (final Cheat ch : l) {
			LinearLayout row = new LinearLayout(a);
			row.setOrientation(LinearLayout.HORIZONTAL);
			row.setGravity(android.view.Gravity.CENTER_VERTICAL);
			CheckBox cb = new CheckBox(a);
			cb.setText(String.format("%s\n0x%06X = %d (%dB)", ch.name, ch.addr, ch.val, ch.size));
			cb.setChecked(ch.on);
			cb.setOnCheckedChangeListener((v, on) -> {
				ch.on = on; saveCheats(a, appPath, l);
				engine.add(() -> {
					long h = handle.get();
					if (h == 0) return;
					if (on) NativeEngine.nMemSet(h, ch.addr, ch.size, ch.val);
					NativeEngine.nMemFreeze(h, ch.addr, ch.size, ch.val, on);
				});
			});
			row.addView(cb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
			row.addView(btn("Ubah", v -> {
				EditText e = new EditText(a);
				e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
				e.setText(String.valueOf(ch.val));
				new AlertDialog.Builder(a, th.light ? AlertDialog.THEME_DEVICE_DEFAULT_LIGHT : AlertDialog.THEME_DEVICE_DEFAULT_DARK)
						.setTitle(ch.name).setView(e)
						.setPositiveButton("OK", (d, w) -> {
							try { ch.val = Integer.parseInt(e.getText().toString().trim()); } catch (NumberFormatException ex) { return; }
							saveCheats(a, appPath, l);
							if (ch.on) engine.add(() -> {
								long h = handle.get();
								if (h != 0) NativeEngine.nMemFreeze(h, ch.addr, ch.size, ch.val, true);
							});
						})
						.setNegativeButton("Batal", null).show();
			}));
			row.addView(btn("Hapus", v -> {
				l.remove(ch); saveCheats(a, appPath, l);
				engine.add(() -> {
					long h = handle.get();
					if (h != 0) NativeEngine.nMemFreeze(h, ch.addr, ch.size, 0, false);
				});
				row.setVisibility(View.GONE);
			}));
			box.addView(row);
		}
		ScrollView sv = new ScrollView(a);
		sv.addView(box);
		new AlertDialog.Builder(a, th.light ? AlertDialog.THEME_DEVICE_DEFAULT_LIGHT : AlertDialog.THEME_DEVICE_DEFAULT_DARK)
				.setTitle("Daftar cheat")
				.setView(sv)
				.setPositiveButton("Tutup", null)
				.show();
	}

	private void apply(int addr, EditText e, boolean freeze) {
		final int v;
		try { v = Integer.parseInt(e.getText().toString().trim()); } catch (NumberFormatException ex) { return; }
		engine.add(() -> {
			long h = handle.get();
			if (h == 0) return;
			NativeEngine.nMemSet(h, addr, sSize, v);
			if (freeze) NativeEngine.nMemFreeze(h, addr, sSize, v, true);
			show(-1);
		});
	}
}
