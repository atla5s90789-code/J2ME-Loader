package ru.playsoftware.j2meloader.engine.gl;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One or more presets / shader files concatenated into a single multi-pass chain ("combo"). */
public final class ShaderChain {
	public static final class Pass {
		public ShaderPreset.Pass cfg;
		public ShaderSource src;
	}

	public static final class Texture {
		public ShaderPreset.Tex cfg;
		public byte[] data;
	}

	public final List<Pass> passes = new ArrayList<>();
	public final List<Texture> textures = new ArrayList<>();
	/** Parameter metadata (first definition wins) and the values to use (defaults, then preset overrides, then user). */
	public final Map<String, ShaderSource.Param> paramMeta = new LinkedHashMap<>();
	public final Map<String, Float> params = new LinkedHashMap<>();

	public static ShaderChain build(ShaderFs fs, List<String> paths, Map<String, Float> userParams) throws IOException {
		ShaderChain c = new ShaderChain();
		Map<String, Float> presetValues = new LinkedHashMap<>();
		for (String path : paths) {
			ShaderPreset preset = ShaderPreset.load(fs, path);
			presetValues.putAll(preset.params);
			for (ShaderPreset.Pass pc : preset.passes) {
				Pass p = new Pass();
				p.cfg = pc;
				try {
					p.src = ShaderSource.load(fs, pc.path);
				} catch (IOException e) {
					throw new IOException(ShaderFs.basename(pc.path) + ": " + e.getMessage(), e);
				}
				for (ShaderSource.Param pm : p.src.params) if (!c.paramMeta.containsKey(pm.name)) c.paramMeta.put(pm.name, pm);
				c.passes.add(p);
			}
			for (ShaderPreset.Tex t : preset.textures) {
				Texture tx = new Texture();
				tx.cfg = t;
				try { tx.data = fs.bytes(t.path); } catch (IOException e) { throw new IOException("tekstur " + t.name + ": " + e.getMessage(), e); }
				c.textures.add(tx);
			}
		}
		if (c.passes.isEmpty()) throw new IOException("tidak ada pass shader");
		for (ShaderSource.Param pm : c.paramMeta.values()) c.params.put(pm.name, pm.def);
		for (Map.Entry<String, Float> e : presetValues.entrySet()) c.params.put(e.getKey(), e.getValue());
		if (userParams != null) for (Map.Entry<String, Float> e : userParams.entrySet()) if (c.params.containsKey(e.getKey())) c.params.put(e.getKey(), e.getValue());
		return c;
	}
}
