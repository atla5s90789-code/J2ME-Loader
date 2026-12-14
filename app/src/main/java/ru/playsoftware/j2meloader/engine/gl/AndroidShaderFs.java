package ru.playsoftware.j2meloader.engine.gl;

import android.content.Context;
import android.content.res.AssetManager;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/** Absolute paths ("/...") are files, everything else is an asset path. */
public final class AndroidShaderFs implements ShaderFs {
	private final AssetManager assets;

	public AndroidShaderFs(Context c) {
		assets = c.getAssets();
	}

	private static byte[] readAll(InputStream in) throws IOException {
		try {
			ByteArrayOutputStream bo = new ByteArrayOutputStream();
			byte[] b = new byte[8192];
			int n;
			while ((n = in.read(b)) > 0) bo.write(b, 0, n);
			return bo.toByteArray();
		} finally {
			in.close();
		}
	}

	@Override
	public byte[] bytes(String path) throws IOException {
		return readAll(path.startsWith("/") ? new FileInputStream(path) : assets.open(path));
	}

	@Override
	public String text(String path) throws IOException {
		return new String(bytes(path), "UTF-8");
	}

	@Override
	public boolean exists(String path) {
		if (path.startsWith("/")) return new File(path).isFile();
		try {
			assets.open(path).close();
			return true;
		} catch (IOException e) {
			return false;
		}
	}

	@Override
	public String find(String dir, String name) {
		if (dir.startsWith("/")) return findFile(new File(dir.isEmpty() ? "/" : dir), name, 0);
		return findAsset(dir, name, 0);
	}

	private static String findFile(File d, String name, int depth) {
		File[] list = d.listFiles();
		if (list == null || depth > 6) return null;
		for (File f : list) if (f.isFile() && f.getName().equals(name)) return f.getPath();
		for (File f : list) {
			if (f.isDirectory()) {
				String r = findFile(f, name, depth + 1);
				if (r != null) return r;
			}
		}
		return null;
	}

	private String findAsset(String dir, String name, int depth) {
		try {
			String[] list = assets.list(dir);
			if (list == null || depth > 6) return null;
			for (String s : list) if (s.equals(name)) return dir.isEmpty() ? s : dir + "/" + s;
			for (String s : list) {
				String sub = dir.isEmpty() ? s : dir + "/" + s;
				String[] inner = assets.list(sub);
				if (inner != null && inner.length > 0) {
					String r = findAsset(sub, name, depth + 1);
					if (r != null) return r;
				}
			}
		} catch (IOException ignored) { }
		return null;
	}
}
