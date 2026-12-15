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
	public static final String EXTRA_APP = "app_path", EXTRA_TITLE = "title";
	private static final int REQ_EXPORT = 1, REQ_IMPORT = 2, REQ_JAR = 3;

	private String appPath, title;
	private TextStore store;
	private final List<String> shown = new ArrayList<>();
	private ArrayAdapter<String> adapter;
	private EditText search;
	private CheckBox onlyTodo;
	private TextView status;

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
		ListView list = new ListView(this);
		adapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_2, android.R.id.text1, shown) {
			@Override public View getView(int pos, View cv, ViewGroup parent) {
				View v = super.getView(pos, cv, parent);
				String k = shown.get(pos), t = store.get(k);
				TextView a = v.findViewById(android.R.id.text1), c = v.findViewById(android.R.id.text2);
				a.setText(k);
				a.setTextSize(14);
				c.setTextSize(13);
				boolean done = !t.isEmpty();
				c.setText(done ? "→ " + t : "(belum diterjemahkan)");
				c.setTextColor(done ? Color.rgb(0x2E, 0x9E, 0x5B) : Color.GRAY);
				return v;
			}
		};
		list.setAdapter(adapter);
		list.setOnItemClickListener((p, v, pos, id) -> edit(shown.get(pos)));
		root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
		LinearLayout bar = new LinearLayout(this);
		bar.setOrientation(LinearLayout.HORIZONTAL);
		bar.addView(btn("Ekspor", v -> pickFile(REQ_EXPORT, "text/tab-separated-values", title + " teks.tsv")), lp());
		bar.addView(btn("Impor", v -> pickFile(REQ_IMPORT, null, null)), lp());
		bar.addView(btn("Bangun JAR", v -> pickFile(REQ_JAR, "application/java-archive", jarName(title))), lp());
		bar.addView(btn("Hapus", v -> confirmClear()), lp());
		root.addView(bar);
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
		status.setText(store.size() + " teks ditemukan, " + store.translated() + " sudah diterjemahkan. Teks baru muncul saat game dimainkan "
				+ "(termasuk teks tersembunyi/terkompresi dan game berfont bitmap). Teks yang berupa gambar utuh belum didukung. Daftar bisa berisi entri teknis; gunakan pencarian.");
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
