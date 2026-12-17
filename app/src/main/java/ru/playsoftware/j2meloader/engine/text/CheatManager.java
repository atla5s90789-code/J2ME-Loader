package ru.playsoftware.j2meloader.engine.text;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import ru.playsoftware.j2meloader.engine.NativeEngine;

/** Finds the game's own cheat/debug switches once per game (cached), remembers which ones the user turned on and applies them. */
public class CheatManager {
	private final Context ctx;
	private final String key;
	private final File jar, cache;
	private List<CheatScanner.Cheat> list;
	private final Set<String> on = new LinkedHashSet<>();

	public CheatManager(Context c, String appPath) {
		ctx = c.getApplicationContext();
		key = Integer.toHexString(String.valueOf(appPath).hashCode());
		jar = new File(appPath, "res.jar");
		cache = new File(c.getFilesDir(), "engine_cheats_" + key + ".txt");
		SharedPreferences p = ctx.getSharedPreferences("engine_cheats", Context.MODE_PRIVATE);
		on.addAll(p.getStringSet(key, new LinkedHashSet<>()));
	}

	/** Blocking: reads the cache or scans the JAR. */
	public synchronized List<CheatScanner.Cheat> list() {
		if (list != null) return list;
		list = new ArrayList<>();
		try {
			if (cache.exists() && cache.lastModified() >= jar.lastModified()) {
				try (BufferedReader r = new BufferedReader(new FileReader(cache))) {
					String l;
					while ((l = r.readLine()) != null) {
						String[] f = l.split("\t", -1);
						if (f.length < 6) continue;
						CheatScanner.Cheat c = new CheatScanner.Cheat();
						c.cls = f[0]; c.field = f[1]; c.on = Integer.parseInt(f[2]); c.score = Integer.parseInt(f[3]); c.label = f[4]; c.where = f[5];
						list.add(c);
					}
				}
				return list;
			}
			list = CheatScanner.scan(jar);
			try (FileWriter w = new FileWriter(cache)) {
				for (CheatScanner.Cheat c : list)
					w.write(c.cls + "\t" + c.field + "\t" + c.on + "\t" + c.score + "\t" + c.label.replace('\t', ' ').replace('\n', ' ') + "\t" + c.where + "\n");
			}
		} catch (Throwable t) { /* no list: the game simply has nothing we could find */ }
		return list;
	}

	private List<CheatScanner.Combo> combos;

	/** Blocking: hard-coded key sequences (cheat codes), cached like the switches. */
	public synchronized List<CheatScanner.Combo> combos() {
		if (combos != null) return combos;
		combos = new ArrayList<>();
		File cf = new File(ctx.getFilesDir(), "engine_combos_" + key + ".txt");
		try {
			if (cf.exists() && cf.lastModified() >= jar.lastModified()) {
				try (BufferedReader r = new BufferedReader(new FileReader(cf))) {
					String l;
					while ((l = r.readLine()) != null) {
						String[] f = l.split("\t", -1);
						if (f.length < 2 || f[1].isEmpty()) continue;
						String[] ks = f[1].split(",");
						CheatScanner.Combo c = new CheatScanner.Combo(); c.where = f[0]; c.keys = new int[ks.length];
						for (int i = 0; i < ks.length; i++) c.keys[i] = Integer.parseInt(ks[i]);
						combos.add(c);
					}
				}
				return combos;
			}
			combos = CheatScanner.combos(jar);
			try (FileWriter w = new FileWriter(cf)) {
				for (CheatScanner.Combo c : combos) {
					StringBuilder b = new StringBuilder();
					for (int k : c.keys) { if (b.length() > 0) b.append(','); b.append(k); }
					w.write(c.where + "\t" + b + "\n");
				}
			}
		} catch (Throwable t) { /* nothing found */ }
		return combos;
	}

	public synchronized boolean isOn(CheatScanner.Cheat c) { return on.contains(c.id()); }

	public synchronized void set(CheatScanner.Cheat c, boolean v) {
		if (v) on.add(c.id()); else on.remove(c.id());
		ctx.getSharedPreferences("engine_cheats", Context.MODE_PRIVATE).edit().putStringSet(key, new LinkedHashSet<>(on)).apply();
	}

	public synchronized int enabledCount() { return on.size(); }

	/** Sends the enabled switches to the running engine (does not scan: uses what is cached, or nothing). */
	public synchronized void push(long h) {
		if (h == 0) return;
		List<CheatScanner.Cheat> l = list;
		if (l == null) { if (on.isEmpty()) return; l = list(); }
		List<String> cs = new ArrayList<>(), fs = new ArrayList<>();
		List<Integer> vs = new ArrayList<>();
		for (CheatScanner.Cheat c : l) if (on.contains(c.id())) { cs.add(c.cls); fs.add(c.field); vs.add(c.on); }
		int[] v = new int[vs.size()];
		for (int i = 0; i < v.length; i++) v[i] = vs.get(i);
		NativeEngine.nSetCheats(h, cs.toArray(new String[0]), fs.toArray(new String[0]), v);
	}
}
