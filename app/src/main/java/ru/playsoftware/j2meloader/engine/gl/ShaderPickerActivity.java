package ru.playsoftware.j2meloader.engine.gl;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Lets the user pick shader files (.glslp/.slangp presets with their shaders and textures, single .glsl/.slang
 * files, or a .zip of a whole folder) and copies them into the app's shader directory.
 */
public class ShaderPickerActivity extends Activity {
	public interface Callback {
		/** Paths of the presets/shaders that were imported; empty when nothing usable was found. */
		void done(List<String> imported, String error);
	}

	private static Callback pending;
	private static final int REQ = 77;

	public static void start(Context c, Callback cb) {
		pending = cb;
		Intent i = new Intent(c, ShaderPickerActivity.class);
		if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
		c.startActivity(i);
	}

	@Override
	protected void onCreate(Bundle b) {
		super.onCreate(b);
		if (b != null) return;
		Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
		i.addCategory(Intent.CATEGORY_OPENABLE);
		i.setType("*/*");
		i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
		try {
			startActivityForResult(i, REQ);
		} catch (Exception e) {
			finish(null, "pemilih berkas tidak tersedia");
		}
	}

	@Override
	protected void onActivityResult(int req, int res, Intent data) {
		super.onActivityResult(req, res, data);
		if (req != REQ || res != RESULT_OK || data == null) { finish(null, null); return; }
		final List<Uri> uris = new ArrayList<>();
		ClipData cd = data.getClipData();
		if (cd != null) for (int i = 0; i < cd.getItemCount(); i++) uris.add(cd.getItemAt(i).getUri());
		else if (data.getData() != null) uris.add(data.getData());
		final Context app = getApplicationContext();
		new Thread(() -> {
			List<String> out = new ArrayList<>();
			String err = null;
			try {
				out = importAll(app, uris);
			} catch (Exception e) {
				err = String.valueOf(e.getMessage());
			}
			final List<String> fo = out;
			final String fe = err;
			new Handler(Looper.getMainLooper()).post(() -> finish(fo, fe));
		}, "ShaderImport").start();
	}

	private void finish(List<String> out, String err) {
		Callback cb = pending;
		pending = null;
		if (cb != null) cb.done(out == null ? new ArrayList<>() : out, err);
		finish();
	}

	private static String displayName(Context c, Uri u) {
		String n = null;
		try (Cursor cur = c.getContentResolver().query(u, null, null, null, null)) {
			if (cur != null && cur.moveToFirst()) n = cur.getString(cur.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME));
		} catch (Exception ignored) { }
		if (n == null) n = u.getLastPathSegment();
		return n == null ? "shader" : n;
	}

	private static String safe(String n) {
		return n.replaceAll("[^A-Za-z0-9._+ -]", "_");
	}

	private static List<String> importAll(Context c, List<Uri> uris) throws Exception {
		if (uris.isEmpty()) return new ArrayList<>();
		String first = displayName(c, uris.get(0));
		String packName = safe(first.replaceFirst("\\.[^.]+$", ""));
		if (packName.isEmpty()) packName = "shader";
		File pack = new File(ShaderLibrary.dir(c), packName);
		pack.mkdirs();
		for (Uri u : uris) {
			String name = displayName(c, u);
			try (InputStream in = c.getContentResolver().openInputStream(u)) {
				if (in == null) continue;
				if (name.toLowerCase(Locale.ROOT).endsWith(".zip")) unzip(in, pack);
				else copy(in, new File(pack, safe(name)));
			}
		}
		List<ShaderLibrary.Entry> all = ShaderLibrary.imported(c);
		List<String> out = new ArrayList<>();
		String prefix = pack.getAbsolutePath() + "/";
		for (ShaderLibrary.Entry e : all) if (e.path.startsWith(prefix)) out.add(e.path);
		return out;
	}

	private static void copy(InputStream in, File dst) throws Exception {
		dst.getParentFile().mkdirs();
		try (OutputStream o = new FileOutputStream(dst)) {
			byte[] b = new byte[16384];
			int n;
			while ((n = in.read(b)) > 0) o.write(b, 0, n);
		}
	}

	private static void unzip(InputStream in, File dir) throws Exception {
		String root = dir.getCanonicalPath() + File.separator;
		try (ZipInputStream z = new ZipInputStream(in)) {
			ZipEntry e;
			while ((e = z.getNextEntry()) != null) {
				if (e.isDirectory()) continue;
				File f = new File(dir, e.getName());
				if (!f.getCanonicalPath().startsWith(root)) continue; // zip-slip
				f.getParentFile().mkdirs();
				try (OutputStream o = new FileOutputStream(f)) {
					byte[] b = new byte[16384];
					int n;
					while ((n = z.read(b)) > 0) o.write(b, 0, n);
				}
			}
		}
	}
}
