package pinkvalley.loader;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/** Texture list in GZDoom's order (FTextureManager::AddTexturesForWad), so name clashes resolve the same way. */
public final class Textures {
	public final List<Texture> all = new ArrayList<>();
	public final int[] palette;
	private final Map<String, List<Texture>> byName = new HashMap<>();
	private final GameData data;
	/** Composite textures get their patches last, because later files may replace the patches of earlier ones. */
	private final List<Runnable> later = new ArrayList<>();

	public Textures(GameData data) {
		this.data = data;
		palette = Image.palette(data.find("PLAYPAL").bytes());
		// GZDoom's built-in invisible sprite: a texture without patches.
		Texture none = add("TNT1A0", Texture.Use.SPRITE, null);
		none.width = none.height = 1;
		none.patches = List.of();
		for (int a = GameData.IWAD; a <= GameData.PK3; a++) load(a);
		later.forEach(Runnable::run);
		later.clear();
	}

	private final Map<Lump, Texture> byFile = new HashMap<>();

	private Texture add(String name, Texture.Use use, Lump lump) {
		Texture t = new Texture(all.size(), name.toUpperCase(Locale.ROOT), use, palette);
		t.lump = lump;
		all.add(t);
		byName.computeIfAbsent(t.name, k -> new ArrayList<>()).add(t);
		return t;
	}

	private void group(int archive, Lump.Ns ns, Texture.Use use) {
		for (Lump l : data.lumps) if (l.archive() == archive && l.ns() == ns && data.find(l.name(), ns) == l && isPicture(l)) add(l.name(), use, l);
	}

	/** Sounds that ended up in a graphics folder must not become textures. */
	private static boolean isPicture(Lump l) {
		return !l.path().endsWith(".mp3");
	}

	private void load(int archive) {
		group(archive, Lump.Ns.SPRITES, Texture.Use.SPRITE);
		group(archive, Lump.Ns.PATCHES, Texture.Use.WALLPATCH);
		Lump pn = last(archive, "PNAMES");
		if (pn != null) for (String t : new String[] {"TEXTURE1", "TEXTURE2"}) {
			Lump l = last(archive, t);
			if (l != null) textureX(l.bytes(), pn.bytes(), t.equals("TEXTURE1"));
		}
		group(archive, Lump.Ns.FLATS, Texture.Use.FLAT);
		group(archive, Lump.Ns.TEXTURES, Texture.Use.OVERRIDE);
		for (Lump l : data.lumps) {
			if (l.archive() != archive) continue;
			boolean misc = l.ns() == Lump.Ns.GRAPHICS || archive == GameData.IWAD && l.ns() == Lump.Ns.GLOBAL && !l.name().startsWith("D_") && !l.name().startsWith("DS") && !l.name().startsWith("DP") && looksLikePatch(l);
			if (misc && isPicture(l)) add(l.name(), Texture.Use.MISC, l);
		}
		for (Lump l : data.all("TEXTURES")) if (l.archive() == archive && l.ns() == Lump.Ns.GLOBAL) definitions(l);
		for (Lump l : data.lumps) {
			if (l.archive() != archive || l.ns() != Lump.Ns.HIRES || data.find(l.name(), Lump.Ns.HIRES) != l) continue;
			List<Texture> old = List.copyOf(byName.getOrDefault(l.name(), List.of()));
			if (old.isEmpty()) add(l.name(), Texture.Use.OVERRIDE, l);
			for (Texture o : old) replace(o, l);
		}
	}

	private void replace(Texture old, Lump l) {
		Texture n = new Texture(old.id, old.name, old.use, palette);
		n.lump = l;
		n.sizeFrom = old;
		n.worldPanning = true;
		all.set(old.id, n);
		byName.get(old.name).replaceAll(t -> t == old ? n : t);
	}

	private Lump last(int archive, String name) {
		Lump r = null;
		for (Lump l : data.all(name)) if (l.archive() == archive && l.ns() == Lump.Ns.GLOBAL) r = l;
		return r;
	}

	private static boolean looksLikePatch(Lump l) {
		byte[] d = l.bytes();
		if (Png.is(d)) return true;
		if (d.length < 13) return false;
		var b = Wad.le(d);
		int w = b.getShort(0), h = b.getShort(2);
		if (w <= 0 || h <= 0 || w > 2048 || h > 2048 || d.length < 8 + 4 * w) return false;
		for (int x = 0; x < w; x++) {
			int o = b.getInt(8 + 4 * x);
			if (o < 8 + 4 * w || o >= d.length) return false;
		}
		return true;
	}

	private void textureX(byte[] d, byte[] pnames, boolean first) {
		var b = Wad.le(d);
		var p = Wad.le(pnames);
		int n = b.getInt(0);
		for (int i = 0; i < n; i++) {
			int o = b.getInt(4 + 4 * i);
			Texture t = add(Wad.name8(d, o), i == 0 && first ? Texture.Use.FIRST : Texture.Use.WALL, null);
			t.worldPanning = (b.getShort(o + 8) & 0x8000) != 0;
			if (d[o + 10] != 0) t.scaleX = (d[o + 10] & 255) / 8.0;
			if (d[o + 11] != 0) t.scaleY = (d[o + 11] & 255) / 8.0;
			t.width = b.getShort(o + 12);
			t.height = b.getShort(o + 14);
			t.patches = new ArrayList<>();
			int c = b.getShort(o + 20);
			for (int k = 0; k < c; k++) {
				int q = o + 22 + 10 * k, num = b.getShort(q + 4) & 0xffff;
				if (num >= p.getInt(0)) continue;
				String patch = Wad.name8(pnames, 4 + 8 * num);
				int x = b.getShort(q), y = b.getShort(q + 2);
				later.add(() -> {
					Texture src = patchSource(patch, t);
					if (src != null) t.patches.add(new Texture.Patch(src, x, y, 0, 0, 1));
				});
			}
		}
	}

	private Texture patchSource(String name, Texture self) {
		List<Texture> l = byName.getOrDefault(name.toUpperCase(Locale.ROOT), List.of());
		for (Texture.Use u : new Texture.Use[] {Texture.Use.WALLPATCH, null}) {
			for (int i = l.size() - 1; i >= 0; i--) if (l.get(i) != self && (u == null ? l.get(i).patches == null || l.get(i).id > self.id || !l.get(i).name.equals(self.name) : l.get(i).use == u)) return l.get(i);
		}
		Lump lump = data.find(name, Lump.Ns.PATCHES, Lump.Ns.TEXTURES, Lump.Ns.GRAPHICS, Lump.Ns.SPRITES, Lump.Ns.FLATS, Lump.Ns.HIRES);
		if (lump == null) lump = data.find(name);
		if (lump == null) return null;
		Texture t = new Texture(-1, name, lump.ns() == Lump.Ns.FLATS ? Texture.Use.FLAT : Texture.Use.WALLPATCH, palette);
		t.lump = lump;
		return t;
	}

	private void definitions(Lump l) {
		Tokens s = new Tokens(l.path(), l.text());
		while (s.more()) {
			String kind = s.next().toLowerCase(Locale.ROOT);
			Texture.Use use = switch (kind) {
				case "texture" -> Texture.Use.OVERRIDE;
				case "sprite" -> Texture.Use.SPRITE;
				case "walltexture" -> Texture.Use.WALL;
				case "flat" -> Texture.Use.FLAT;
				case "graphic" -> Texture.Use.MISC;
				default -> throw s.error("unknown definition '" + kind + "'");
			};
			s.accept("optional");
			String name = s.next();
			s.expect(",");
			int w = s.integer();
			s.expect(",");
			int h = s.integer();
			Texture t = add(name, use, null);
			t.width = w;
			t.height = h;
			t.patches = new ArrayList<>();
			t.left = t.top = 0;
			if (!s.accept("{")) continue;
			while (!s.accept("}")) {
				String k = s.next().toLowerCase(Locale.ROOT);
				switch (k) {
					case "xscale" -> t.scaleX = s.number();
					case "yscale" -> t.scaleY = s.number();
					case "worldpanning" -> t.worldPanning = true;
					case "nodecals" -> t.noDecals = true;
					case "nulltexture", "notrim" -> { }
					case "offset" -> { t.left = s.integer(); s.expect(","); t.top = s.integer(); }
					case "patch", "graphic" -> {
						String pn = s.next();
						s.expect(",");
						int x = s.integer();
						s.expect(",");
						int y = s.integer();
						int flip = 0, rot = 0;
						if (s.accept("{")) while (!s.accept("}")) {
							switch (s.next().toLowerCase(Locale.ROOT)) {
								case "flipx" -> flip ^= 1;
								case "flipy" -> flip ^= 2;
								case "rotate" -> rot = Math.floorMod(s.integer(), 360);
								default -> throw s.error("unsupported patch property");
							}
						}
						int f = flip, turn = rot;
						later.add(() -> {
							Texture src = patchSource(pn, t);
							if (src == null) throw new LoadException("Texture " + t.name + " has the missing patch " + pn);
							t.patches.add(new Texture.Patch(src, x, y, f, turn, 1));
						});
					}
					default -> throw s.error("unknown texture property '" + k + "'");
				}
			}
		}
	}

	/** The texture of exactly this file. Pictures of models are in no texture group, so they get their own. */
	private Texture file(Lump l) {
		for (Texture t : all) if (t.lump == l) return t;
		Texture t = new Texture(all.size(), l.path(), Texture.Use.MISC, palette);
		t.lump = l;
		all.add(t);
		return t;
	}

	/** FTextureManager::CheckForTexture with TryAny and Overridable. Null means "no texture" or missing. */
	public Texture find(String name, Texture.Use use) {
		if (name == null || name.isEmpty() || name.equals("-")) return null;
		String n = name.toUpperCase(Locale.ROOT);
		if (n.length() > 8) {
			Lump l = data.path(name);
			if (l != null) return byFile.computeIfAbsent(l, this::file);
			n = n.substring(0, 8);
		}
		List<Texture> l = byName.get(n);
		if (l == null) return null;
		Texture any = null;
		for (int i = l.size() - 1; i >= 0; i--) {
			Texture t = l.get(i);
			if (use == null || t.use == Texture.Use.OVERRIDE || t.use == use) return t;
			if (t.use == Texture.Use.FIRST && use == Texture.Use.WALL) return null;
			if (any == null || any.use == Texture.Use.MISC && t.use != Texture.Use.MISC) any = t;
		}
		return any;
	}

	/** Every name of a group, sorted. Used by the sprite table. */
	public TreeSet<String> names(Texture.Use use) {
		TreeSet<String> r = new TreeSet<>();
		for (Texture t : all) if (t.use == use) r.add(t.name);
		return r;
	}
}
