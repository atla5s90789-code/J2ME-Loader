package ru.playsoftware.j2meloader.engine.text;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import ru.playsoftware.j2meloader.engine.EngineTheme;

/** Edit the texts the game showed: search, translate one by one, export/import a TSV file and build a new JAR. */
public class TextEditorActivity extends Activity {
	/** Row width the running game was seen to cut its text at (0 = not seen). */
	public static int detectedCols;
	public static final String EXTRA_APP = "app_path", EXTRA_TITLE = "title";
	private static final int REQ_EXPORT = 1, REQ_IMPORT = 2, REQ_JAR = 3;

	private String appPath, title;
	private TextStore store;
	private final List<String> shown = new ArrayList<>();
	private ArrayAdapter<String> adapter;
	private EditText search;
	private CheckBox onlyTodo;
	private TextView status;
	private final java.util.Set<String> selected = new java.util.LinkedHashSet<>();
	private volatile boolean cancelTr;
	private CheckBox pickMode;

	public static void start(android.content.Context c, String appPath, String title) {
		Intent i = new Intent(c, TextEditorActivity.class);
		i.putExtra(EXTRA_APP, appPath).putExtra(EXTRA_TITLE, title);
		if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
		c.startActivity(i);
	}

	/** Suggested file name for the rebuilt JAR. */
	public static String jarName(String title) {
		String t = title == null ? "game" : title.replaceAll("[^\\p{L}\\p{N} ._-]", "").trim();
		return (t.isEmpty() ? "game" : t) + " (teks).jar";
	}

	/** Builds the new JAR from the game's original res.jar into the stream. Returns a one-line summary. */
	public static String buildJar(android.content.Context c, TextStore store, String appPath, OutputStream out) throws Exception {
		String[][] kv = store.arrays();
		java.util.LinkedHashMap<String, String> m = new java.util.LinkedHashMap<>();
		for (int i = 0; i < kv[0].length; i++) m.put(kv[0][i], kv[1][i]);
		JarPatcher.Result r = JarPatcher.build(new File(appPath, "res.jar"), m, store.overlayTsv(), out, new ru.playsoftware.j2meloader.engine.EngineSettings(c, appPath).textKeepSize);
		return r.overlayPairs + " teks terjemahan, " + r.classStrings + " string di kode, " + r.resourcesPatched + " berkas teks & " + r.tablesPatched + " tabel & " + r.runFiles + " berkas data teks diganti langsung";
	}

	@Override
	protected void onCreate(Bundle b) {
		super.onCreate(b);
		appPath = getIntent().getStringExtra(EXTRA_APP);
		title = getIntent().getStringExtra(EXTRA_TITLE);
		store = TextStore.get(this, appPath);
		LinearLayout root = new LinearLayout(this);
		root.setOrientation(LinearLayout.VERTICAL);
		root.setPadding(24, 24, 24, 12);
		TextView head = new TextView(this);
		head.setTextSize(17);
		head.setText("Teks: " + (title == null ? "" : title));
		root.addView(head);
		status = new TextView(this);
		status.setTextSize(12);
		root.addView(status);
		search = new EditText(this);
		search.setHint("Cari teks atau terjemahan…");
		search.setSingleLine();
		search.addTextChangedListener(new TextWatcher() {
			@Override public void beforeTextChanged(CharSequence s, int a, int b2, int c) { }
			@Override public void onTextChanged(CharSequence s, int a, int b2, int c) { refresh(); }
			@Override public void afterTextChanged(Editable s) { }
		});
		root.addView(search);
		onlyTodo = new CheckBox(this);
		onlyTodo.setText("Hanya yang belum diterjemahkan");
		onlyTodo.setOnCheckedChangeListener((v, c) -> refresh());
		root.addView(onlyTodo);
		pickMode = new CheckBox(this);
		pickMode.setText("Mode pilih: ketuk teks untuk mencentang satu per satu");
		pickMode.setOnCheckedChangeListener((v, c) -> refresh());
		root.addView(pickMode);
		ListView list = new ListView(this);
		adapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_2, android.R.id.text1, shown) {
			@Override public View getView(int pos, View cv, ViewGroup parent) {
				View v = super.getView(pos, cv, parent);
				String k = shown.get(pos), t = store.get(k);
				TextView a = v.findViewById(android.R.id.text1), c = v.findViewById(android.R.id.text2);
				a.setText((selected.contains(k) ? "☑ " : pickMode.isChecked() ? "☐ " : "") + k);
				v.setBackgroundColor(selected.contains(k) ? Color.argb(40, 0x2E, 0x9E, 0x5B) : Color.TRANSPARENT);
				a.setTextSize(14);
				c.setTextSize(13);
				boolean done = !t.isEmpty();
				c.setText(done ? "→ " + t : "(belum diterjemahkan)");
				c.setTextColor(done ? Color.rgb(0x2E, 0x9E, 0x5B) : Color.GRAY);
				return v;
			}
		};
		list.setAdapter(adapter);
		list.setOnItemClickListener((p, v, pos, id) -> { if (pickMode.isChecked() || !selected.isEmpty()) toggle(shown.get(pos)); else edit(shown.get(pos)); });
		list.setOnItemLongClickListener((p, v, pos, id) -> { toggle(shown.get(pos)); return true; });
		root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
		LinearLayout bar = new LinearLayout(this);
		bar.setOrientation(LinearLayout.HORIZONTAL);
		bar.addView(btn("Ekspor", v -> pickFile(REQ_EXPORT, "text/tab-separated-values", title + " teks.tsv")), lp());
		bar.addView(btn("Impor", v -> pickFile(REQ_IMPORT, null, null)), lp());
		bar.addView(btn("Bangun JAR", v -> pickFile(REQ_JAR, "application/java-archive", jarName(title))), lp());
		bar.addView(btn("Hapus", v -> confirmClear()), lp());
		root.addView(bar);
		LinearLayout bar2 = new LinearLayout(this);
		bar2.setOrientation(LinearLayout.HORIZONTAL);
		bar2.addView(btn("Pilih semua", v -> { boolean all = selected.containsAll(shown); if (all) selected.removeAll(shown); else selected.addAll(shown); refresh(); }), lp());
		bar2.addView(btn("Batal pilih", v -> { selected.clear(); refresh(); }), lp());
		bar2.addView(btn("Terjemah otomatis", v -> autoDialog()), lp());
		root.addView(bar2);
		setContentView(root);
		refresh();
	}

	private LinearLayout.LayoutParams lp() {
		return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
	}

	private Button btn(String t, View.OnClickListener l) {
		Button b = new Button(this);
		b.setText(t);
		b.setAllCaps(false);
		b.setTextSize(12);
		b.setOnClickListener(l);
		return b;
	}

	private void refresh() {
		String q = search.getText().toString().toLowerCase();
		boolean todo = onlyTodo.isChecked();
		shown.clear();
		for (String k : store.keys()) {
			String t = store.get(k);
			if (todo && !t.isEmpty()) continue;
			if (!q.isEmpty() && !k.toLowerCase().contains(q) && !t.toLowerCase().contains(q)) continue;
			shown.add(k);
		}
		adapter.notifyDataSetChanged();
		status.setText((selected.isEmpty() ? "" : selected.size() + " dipilih. ") + store.size() + " teks ditemukan, " + store.translated() + " sudah diterjemahkan. Teks baru muncul saat game dimainkan "
				+ "(termasuk teks tersembunyi/terkompresi dan game berfont bitmap). Teks yang berupa gambar utuh belum didukung. Tekan lama untuk memilih beberapa teks. Daftar bisa berisi entri teknis; gunakan pencarian.");
	}

	private void toggle(String k) {
		if (!selected.remove(k)) selected.add(k);
		refresh();
	}

	private void autoDialog() {
		final Translator.Config cfg = Translator.load(this);
		LinearLayout l = new LinearLayout(this);
		l.setOrientation(LinearLayout.VERTICAL);
		l.setPadding(40, 16, 40, 0);
		android.widget.Spinner sp = new android.widget.Spinner(this);
		sp.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, Translator.NAMES));
		sp.setSelection(cfg.provider);
		l.addView(sp);
		EditText src = field(l, "Bahasa asal (kode, mis. en, ja, zh, auto)", cfg.src);
		EditText tgt = field(l, "Bahasa tujuan (kode, mis. id)", cfg.tgt);
		EditText base = field(l, "Alamat server (boleh diubah)", cfg.base);
		EditText key = field(l, "Kunci API", cfg.key);
		EditText model = field(l, "Nama model Gemini (isi sesuai akunmu)", cfg.model);
		EditText email = field(l, "Email (opsional, menaikkan batas harian MyMemory)", cfg.email);
		EditText hint = field(l, "Petunjuk tambahan untuk AI (opsional, mis. gaya bahasa)", cfg.hint);
		EditText wcols = field(l, "Lebar baris game (jumlah huruf per baris; 0 = tidak diatur). Isi bila game memotong teks tiap N huruf, mis. 10: teks disusun per kata dan diisi spasi supaya kata tidak putus", cfg.wrapCols > 0 ? String.valueOf(cfg.wrapCols) : detectedCols > 0 ? String.valueOf(detectedCols) : "0");
		if (detectedCols > 0) ((TextView) wcols.getTag()).setText("Lebar baris game - TERDETEKSI dari game: " + detectedCols + " huruf per baris (0 = tidak diatur). Teks disusun per kata dan diisi spasi supaya kata tidak putus di batas baris/halaman");
		wcols.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
		CheckBox upper = new CheckBox(this); upper.setText("Pertahankan HURUF BESAR bila asli huruf besar"); upper.setChecked(cfg.keepUpper); l.addView(upper);
		CheckBox over = new CheckBox(this); over.setText("Timpa terjemahan yang sudah ada"); over.setChecked(cfg.overwrite); l.addView(over);
		android.widget.RadioGroup rg = new android.widget.RadioGroup(this);
		String[] scopes = {"Yang dipilih (" + selected.size() + ")", "Hasil pencarian/filter sekarang (" + shown.size() + ")", "Semua teks (" + store.size() + ")"};
		for (int i = 0; i < 3; i++) { android.widget.RadioButton rb = new android.widget.RadioButton(this); rb.setText(scopes[i]); rb.setId(100 + i); rg.addView(rb); }
		rg.check(selected.isEmpty() ? 101 : 100);
		l.addView(rg);
		TextView note = new TextView(this);
		note.setTextSize(11);
		note.setText("Teks dikirim ke layanan yang kamu pilih lewat internet. Kunci hanya disimpan di perangkat ini. Google Translate tanpa kunci memakai jalur tidak resmi dan bisa dibatasi sewaktu-waktu.");
		l.addView(note);
		Runnable vis = () -> {
			int p = sp.getSelectedItemPosition();
			base.setVisibility(p == 2 || p == 3 || p == 4 ? View.VISIBLE : View.GONE);
			key.setVisibility(p == 3 || p == 4 ? View.VISIBLE : View.GONE);
			model.setVisibility(p == 4 ? View.VISIBLE : View.GONE);
			hint.setVisibility(p == 4 ? View.VISIBLE : View.GONE);
			email.setVisibility(p == 1 ? View.VISIBLE : View.GONE);
		};
		sp.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
			boolean first = true;
			@Override public void onItemSelected(android.widget.AdapterView<?> a, View v, int pos, long id) {
				if (!first) { Translator.loadProvider(TextEditorActivity.this, cfg, pos); base.setText(cfg.base); key.setText(cfg.key); }
				first = false;
				vis.run();
			}
			@Override public void onNothingSelected(android.widget.AdapterView<?> a) { }
		});
		vis.run();
		android.widget.ScrollView sv = new android.widget.ScrollView(this);
		sv.addView(l);
		EngineTheme.builder(this).setTitle("Terjemah otomatis").setView(sv)
				.setPositiveButton("Mulai", (d, w) -> {
					cfg.provider = sp.getSelectedItemPosition();
					cfg.src = src.getText().toString().trim(); cfg.tgt = tgt.getText().toString().trim();
					cfg.base = base.getText().toString().trim(); cfg.key = key.getText().toString().trim();
					cfg.model = model.getText().toString().trim(); cfg.email = email.getText().toString().trim(); cfg.hint = hint.getText().toString().trim();
					cfg.keepUpper = upper.isChecked(); cfg.overwrite = over.isChecked();
					try { cfg.wrapCols = Math.max(0, Math.min(80, Integer.parseInt(wcols.getText().toString().trim()))); } catch (Exception ex) { cfg.wrapCols = 0; }
					Translator.save(this, cfg);
					List<String> src2 = new ArrayList<>();
					int sc = rg.getCheckedRadioButtonId() - 100;
					List<String> pool = sc == 0 ? new ArrayList<>(selected) : sc == 1 ? new ArrayList<>(shown) : new ArrayList<>(store.keys());
					for (String k : pool) if (cfg.overwrite || store.get(k).isEmpty()) src2.add(k);
					if (src2.isEmpty()) { Toast.makeText(this, "Tidak ada teks yang perlu diterjemahkan di cakupan itu.", Toast.LENGTH_LONG).show(); return; }
					runAuto(cfg, src2);
				})
				.setNegativeButton("Batal", null).show();
	}

	private EditText field(LinearLayout l, String hint, String v) {
		TextView t = new TextView(this); t.setText(hint); t.setTextSize(12); l.addView(t);
		EditText e = new EditText(this); e.setSingleLine(); e.setText(v); e.setTag(t);
		l.addView(e);
		return e;
	}

	private void runAuto(Translator.Config cfg, List<String> items) {
		cancelTr = false;
		final TextView msg = new TextView(this);
		msg.setPadding(48, 24, 48, 0);
		msg.setText("Menyiapkan…");
		final android.app.Dialog dlg = EngineTheme.builder(this).setTitle("Menerjemahkan " + items.size() + " teks").setView(msg).setCancelable(false)
				.setNegativeButton("Hentikan", (d, w) -> cancelTr = true).show();
		new Thread(() -> {
			Translator tr = new Translator(cfg);
			int done = 0, fail = 0, at = 0;
			String err = null;
			int bs = tr.batchSize();
			while (at < items.size() && !cancelTr) {
				List<String> part = items.subList(at, Math.min(items.size(), at + bs));
				try {
					String[] r = tr.translate(part);
					for (int i = 0; i < part.size(); i++) { if (r[i] != null) { store.set(part.get(i), Translator.wrapPad(r[i], cfg.wrapCols)); done++; } else fail++; }
				} catch (Throwable t) {
					err = String.valueOf(t.getMessage() != null ? t.getMessage() : t);
					fail += part.size();
					if (items.size() - at <= bs || fail >= 3 * bs + 3) break;   // the service keeps refusing: stop
				}
				at += part.size();
				final String m = at + " / " + items.size() + "  (berhasil " + done + ", gagal " + fail + ")";
				runOnUiThread(() -> msg.setText(m));
				if (done % 20 == 0) store.save();
				try { Thread.sleep(tr.delayMs()); } catch (InterruptedException ignored) { }
			}
			store.save();
			final String fin = "Selesai: " + done + " diterjemahkan, " + fail + " dilewati/gagal." + (err == null ? "" : "\nKesalahan terakhir: " + err);
			runOnUiThread(() -> { dlg.dismiss(); refresh(); EngineTheme.builder(this).setTitle("Terjemah otomatis").setMessage(fin + "\nPeriksa hasilnya; teks yang berubah akan langsung dipakai game bila game sedang berjalan.").setPositiveButton("OK", null).show(); });
		}, "AutoTranslate").start();
	}

	private void edit(String key) {
		LinearLayout l = new LinearLayout(this);
		l.setOrientation(LinearLayout.VERTICAL);
		l.setPadding(48, 16, 48, 0);
		TextView o = new TextView(this);
		o.setTextIsSelectable(true);
		o.setText(key);
		o.setTextSize(15);
		l.addView(o);
		EditText e = new EditText(this);
		e.setText(store.get(key));
		e.setHint("Terjemahan (kosong = tidak diubah)");
		e.setMinLines(2);
		e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
		l.addView(e);
		EngineTheme.builder(this)
				.setTitle("Ubah teks")
				.setView(l)
				.setPositiveButton("Simpan", (d, w) -> { store.set(key, e.getText().toString()); store.save(); refresh(); })
				.setNeutralButton("Salin asli", (d, w) -> { store.set(key, key); store.save(); refresh(); })
				.setNegativeButton("Batal", null)
				.show();
	}

	private void confirmClear() {
		EngineTheme.builder(this)
				.setTitle("Hapus semua teks?")
				.setMessage("Seluruh daftar teks dan terjemahan game ini dihapus. Daftar terisi lagi saat game dimainkan.")
				.setPositiveButton("Hapus", (d, w) -> { store.clear(); store.save(); refresh(); })
				.setNegativeButton("Batal", null)
				.show();
	}

	private void pickFile(int req, String mime, String name) {
		Intent i;
		if (req == REQ_IMPORT) {
			i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
			i.setType("*/*");
			i.addCategory(Intent.CATEGORY_OPENABLE);
		} else {
			if (req == REQ_JAR && store.translated() == 0)
				Toast.makeText(this, "Belum ada terjemahan; JAR hanya akan berisi salinan asli.", Toast.LENGTH_LONG).show();
			i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
			i.setType(mime);
			i.addCategory(Intent.CATEGORY_OPENABLE);
			i.putExtra(Intent.EXTRA_TITLE, name);
		}
		try { startActivityForResult(i, req); } catch (Exception e) { Toast.makeText(this, "Tidak ada pemilih berkas: " + e.getMessage(), Toast.LENGTH_LONG).show(); }
	}

	@Override
	protected void onActivityResult(int req, int res, Intent data) {
		super.onActivityResult(req, res, data);
		if (res != RESULT_OK || data == null || data.getData() == null) return;
		final Uri uri = data.getData();
		store.save();
		new Thread(() -> {
			String msg;
			try {
				if (req == REQ_EXPORT) {
					try (OutputStream o = getContentResolver().openOutputStream(uri)) { o.write(store.exportTsv().getBytes(StandardCharsets.UTF_8)); }
					msg = "Ekspor selesai: " + store.size() + " teks";
				} else if (req == REQ_IMPORT) {
					ByteArrayOutputStream bo = new ByteArrayOutputStream();
					try (InputStream in = getContentResolver().openInputStream(uri)) {
						byte[] b = new byte[8192]; int n;
						while ((n = in.read(b)) > 0) bo.write(b, 0, n);
					}
					int n = store.importTsv(new String(bo.toByteArray(), StandardCharsets.UTF_8));
					store.save();
					msg = "Impor selesai: " + n + " baris diperbarui/ditambah";
				} else {
					try (OutputStream o = getContentResolver().openOutputStream(uri)) { msg = "JAR dibuat: " + buildJar(this, store, appPath, o); }
					EngineJarMark.mark(this, appPath, store);
				}
			} catch (Throwable t) {
				msg = "Gagal: " + t;
			}
			final String m = msg;
			runOnUiThread(() -> { Toast.makeText(this, m, Toast.LENGTH_LONG).show(); refresh(); });
		}, "TextIO").start();
	}

	@Override
	protected void onPause() {
		store.save();
		super.onPause();
	}
}
