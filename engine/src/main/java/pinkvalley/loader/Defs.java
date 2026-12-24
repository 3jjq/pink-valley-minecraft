package pinkvalley.loader;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The smaller text lumps: ANIMDEFS, MODELDEF, GLDEFS, DECALDEF and TRNSLATE. */
public final class Defs {
	public record Frame(Texture texture, int tics) {}
	public record Decal(String name, Texture texture, double scaleX, double scaleY, boolean flipX, boolean flipY) {}

	public static final class Model {
		public String actor, mesh, skin;
		public double[] scale = {1, 1, 1}, offset = new double[3];
		public double rollOffset;
		public boolean actorPitch, actorRoll;
		/** sprite + frame letter, for example "CARSA". */
		public final List<String> frames = new ArrayList<>();
	}

	/** Texture id to its animation. */
	public final Map<Integer, List<Frame>> animations = new HashMap<>();
	public final List<Texture> warped = new ArrayList<>();
	/** "sprite+frame" of an actor class to its model. */
	public final Map<String, Model> models = new HashMap<>();
	public final List<Model> modelList = new ArrayList<>();
	/** Sprite lump to brightmap; all of the mod's entries also disable full bright. */
	public final Map<String, Texture> brightmaps = new HashMap<>();
	public final Map<String, Decal> decals = new HashMap<>();
	/** Name to palette index table. */
	public final Map<String, byte[]> translations = new HashMap<>();
	/** Things the original names but does not contain. */
	public final List<String> missing = new ArrayList<>();

	private final Textures tex;

	public Defs(GameData data, Textures tex) {
		this.tex = tex;
		for (Lump l : data.all("ANIMDEFS")) anim(new Tokens(l.path(), l.text()));
		for (Lump l : data.all("MODELDEF")) model(new Tokens(l.path(), l.text()));
		for (Lump l : data.all("GLDEFS")) gl(new Tokens(l.path(), l.text()));
		for (Lump l : data.all("DECALDEF")) decal(new Tokens(l.path(), l.text()));
		for (Lump l : data.all("TRNSLATE")) translation(new Tokens(l.path(), l.text()));
	}

	private void anim(Tokens s) {
		while (s.more()) {
			String k = s.next().toLowerCase(Locale.ROOT);
			if (k.equals("warp")) {
				Texture.Use u = use(s, s.next());
				Texture t = tex.find(s.next(), u);
				if (t != null) warped.add(t);
				continue;
			}
			Texture.Use u = use(s, k);
			String name = s.next();
			Texture base = tex.find(name, u);
			if (base == null) missing.add("ANIMDEFS " + name);
			List<Frame> f = new ArrayList<>();
			while (s.accept("pic")) {
				String p = s.next();
				s.expect("tics");
				int tics = (int) s.number();
				Texture t = tex.find(p, u);
				if (t == null) missing.add("ANIMDEFS " + p);
				else f.add(new Frame(t, tics));
			}
			if (base != null && !f.isEmpty()) animations.put(base.id, f);
		}
	}

	private static Texture.Use use(Tokens s, String k) {
		return switch (k.toLowerCase(Locale.ROOT)) {
			case "texture" -> Texture.Use.WALL;
			case "flat" -> Texture.Use.FLAT;
			default -> throw s.error("unknown kind " + k);
		};
	}

	private void model(Tokens s) {
		while (s.more()) {
			s.expect("model");
			Model m = new Model();
			m.actor = s.next().toLowerCase(Locale.ROOT);
			String path = "";
			s.expect("{");
			while (!s.accept("}")) {
				String k = s.next().toLowerCase(Locale.ROOT);
				switch (k) {
					case "path" -> path = s.next() + "/";
					case "model" -> { s.integer(); m.mesh = path + s.next(); }
					case "skin" -> { s.integer(); m.skin = path + s.next(); }
					case "scale" -> { for (int i = 0; i < 3; i++) m.scale[i] = s.number(); }
					case "offset" -> { for (int i = 0; i < 3; i++) m.offset[i] = s.number(); }
					case "rolloffset" -> {
						m.rollOffset = s.number();
						// One entry has two extra zeros, which GZDoom skips.
						while (s.sameLine() && !s.peek().equals("}")) s.next();
					}
					case "useactorpitch" -> m.actorPitch = true;
					case "useactorroll" -> m.actorRoll = true;
					case "frameindex" -> { m.frames.add((s.next() + s.next()).toUpperCase(Locale.ROOT)); s.integer(); s.integer(); }
					default -> throw s.error("unknown model key " + k);
				}
			}
			modelList.add(m);
			for (String f : m.frames) models.put(m.actor + ":" + f, m);
		}
	}

	private void gl(Tokens s) {
		while (s.more()) {
			s.expect("brightmap");
			s.expect("sprite");
			String n = s.next().toUpperCase(Locale.ROOT);
			s.expect("{");
			while (!s.accept("}")) {
				if (s.accept("disablefullbright")) continue;
				s.expect("map");
				String map = s.next();
				Texture t = tex.find(map, null);
				if (t == null) missing.add("GLDEFS " + map);
				else brightmaps.put(n, t);
			}
		}
	}

	private void decal(Tokens s) {
		while (s.more()) {
			s.expect("decal");
			String n = s.next().toLowerCase(Locale.ROOT);
			Texture t = null;
			double x = 1, y = 1;
			boolean fx = false, fy = false;
			s.expect("{");
			while (!s.accept("}")) {
				String k = s.next().toLowerCase(Locale.ROOT);
				switch (k) {
					case "pic" -> { String p = s.next(); t = tex.find(p, null); if (t == null) missing.add("DECALDEF " + p); }
					case "x-scale" -> x = s.number();
					case "y-scale" -> y = s.number();
					case "randomflipx" -> fx = true;
					case "randomflipy" -> fy = true;
					default -> throw s.error("unknown decal key " + k);
				}
			}
			if (t != null) decals.put(n, new Decal(n, t, x, y, fx, fy));
		}
	}

	private void translation(Tokens s) {
		while (s.more()) {
			String n = s.next().toLowerCase(Locale.ROOT);
			s.expect("=");
			byte[] map = new byte[256];
			for (int i = 0; i < 256; i++) map[i] = (byte) i;
			do {
				for (String part : s.next().split(",")) range(map, part);
			} while (s.accept(","));
			translations.put(n, map);
		}
	}

	/** "a:b=c:d" maps one palette range to another. */
	public static void range(byte[] map, String part) {
		String[] h = part.split("=");
		String[] a = h[0].split(":"), b = h[1].split(":");
		int a1 = Integer.parseInt(a[0].trim()), a2 = Integer.parseInt(a[1].trim()), b1 = Integer.parseInt(b[0].trim()), b2 = Integer.parseInt(b[1].trim());
		if (a1 > a2) { int t = a1; a1 = a2; a2 = t; t = b1; b1 = b2; b2 = t; }
		for (int i = a1; i <= a2; i++) map[i] = (byte) (a1 == a2 ? b1 : b1 + (int) ((double) (i - a1) * (b2 - b1) / (a2 - a1)));
	}
}
