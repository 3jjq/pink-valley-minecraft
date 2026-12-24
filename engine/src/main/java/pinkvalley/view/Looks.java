package pinkvalley.view;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import pinkvalley.loader.Defs;
import pinkvalley.loader.Texture;
import pinkvalley.loader.Textures;

/** Finds textures by name quickly and answers questions about their pictures. */
public final class Looks {
	public final Textures textures;
	public final Defs defs;
	private final Map<String, Texture> walls = new HashMap<>(), flats = new HashMap<>(), sprites = new HashMap<>();
	private final Map<Texture, Boolean> soft = new HashMap<>();

	public Looks(Textures textures, Defs defs) {
		this.textures = textures;
		this.defs = defs;
	}

	private Texture get(Map<String, Texture> m, String name, Texture.Use use) {
		if (name == null || name.isEmpty() || name.equals("-")) return null;
		return m.computeIfAbsent(name, n -> textures.find(n, use));
	}

	public Texture wall(String n) { return get(walls, n, Texture.Use.WALL); }
	public Texture flat(String n) { return get(flats, n, Texture.Use.FLAT); }
	public Texture sprite(String n) { return get(sprites, n, Texture.Use.SPRITE); }

	/** Has pixels that are neither solid nor empty. */
	boolean soft(Texture t) {
		return soft.computeIfAbsent(t, k -> {
			for (int p : k.image().argb) if (p >>> 24 != 0 && p >>> 24 != 255) return true;
			return false;
		});
	}

	/** Current picture of an animated texture. */
	public Texture now(Texture t, double tics) {
		List<Defs.Frame> f = t == null ? null : defs.animations.get(t.id);
		if (f == null) return t;
		int all = 0;
		for (Defs.Frame i : f) all += i.tics();
		double at = tics % all;
		for (Defs.Frame i : f) if ((at -= i.tics()) < 0) return i.texture();
		return t;
	}
}
