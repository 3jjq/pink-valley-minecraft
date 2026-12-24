package pinkvalley.loader;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import pinkvalley.core.Bsp;
import pinkvalley.core.LevelMap;
import pinkvalley.core.Line;
import pinkvalley.core.MapThing;
import pinkvalley.core.Plane;
import pinkvalley.core.Sector;
import pinkvalley.core.Side;
import pinkvalley.core.Vertex;

/** Reads a map WAD in Hexen or UDMF format. Unknown properties are collected instead of being ignored silently. */
public final class MapLoader {
	private static final int SET_IDENTIFICATION = 121, SET_PORTAL = 156, PLANE_ALIGN = 181;
	private static final int[] ACTIVATION = {Line.CROSS, Line.USE, Line.MONSTER_CROSS, Line.IMPACT, Line.PUSH, Line.MISSILE_CROSS, Line.USE_THROUGH, Line.IMPACT | Line.MISSILE_CROSS};

	private final List<Vertex> vertices = new ArrayList<>();
	private final List<Side> sides = new ArrayList<>();
	private final List<Integer> sideSectors = new ArrayList<>();
	private final List<Sector> sectors = new ArrayList<>();
	private final List<MapThing> things = new ArrayList<>();
	private final List<RawLine> lines = new ArrayList<>();
	public final List<String> unknown = new ArrayList<>();

	private static final class RawLine {
		int v1, v2, front = -1, back = -1, flags, activation, special, lock;
		int[] args = new int[5];
		List<Integer> ids = new ArrayList<>();
		double alpha = 1;
	}

	public LevelMap load(GameData data, String mapName) {
		Lump l = data.path("maps/" + mapName + ".wad");
		if (l == null) throw new LoadException("The PK3 has no map " + mapName);
		Wad wad = new Wad(l.bytes());
		byte[] text = wad.find("TEXTMAP");
		if (text != null) udmf(mapName, text);
		else hexen(mapName, wad);
		LevelMap m = new LevelMap(mapName);
		m.behavior = wad.find("BEHAVIOR");
		if (m.behavior != null && m.behavior.length == 0) m.behavior = null;
		build(m, wad.find("ZNODES"));
		return m;
	}

	private void hexen(String map, Wad wad) {
		byte[] v = need(wad, "VERTEXES", map), l = need(wad, "LINEDEFS", map), s = need(wad, "SIDEDEFS", map), c = need(wad, "SECTORS", map), t = need(wad, "THINGS", map);
		var b = Wad.le(v);
		for (int o = 0; o + 4 <= v.length; o += 4) vertices.add(new Vertex(b.getShort(o), b.getShort(o + 2)));
		b = Wad.le(c);
		for (int o = 0; o + 26 <= c.length; o += 26) {
			Sector q = new Sector(sectors.size());
			q.setHeights(b.getShort(o), b.getShort(o + 2));
			q.surface[0].texture = Wad.name8(c, o + 4);
			q.surface[1].texture = Wad.name8(c, o + 12);
			q.lightlevel = b.getShort(o + 20);
			q.special = b.getShort(o + 22) & 0xffff;
			if (b.getShort(o + 24) != 0) q.addTag(b.getShort(o + 24));
			sectors.add(q);
		}
		b = Wad.le(s);
		for (int o = 0; o + 30 <= s.length; o += 30) {
			Side q = new Side(sides.size());
			for (int i = 0; i < 3; i++) {
				q.offsetX[i] = b.getShort(o);
				q.offsetY[i] = b.getShort(o + 2);
			}
			q.texture[Side.TOP] = Wad.name8(s, o + 4);
			q.texture[Side.BOTTOM] = Wad.name8(s, o + 12);
			q.texture[Side.MID] = Wad.name8(s, o + 20);
			sides.add(q);
			sideSectors.add(b.getShort(o + 28) & 0xffff);
		}
		b = Wad.le(l);
		for (int o = 0; o + 16 <= l.length; o += 16) {
			RawLine q = new RawLine();
			q.v1 = b.getShort(o) & 0xffff;
			q.v2 = b.getShort(o + 2) & 0xffff;
			int f = b.getShort(o + 4) & 0xffff;
			q.activation = ACTIVATION[f >> 10 & 7];
			if (q.activation == Line.IMPACT) q.activation |= Line.MISSILE_CROSS;
			q.flags = f & ~0x1c00;
			q.special = l[o + 6] & 255;
			for (int i = 0; i < 5; i++) q.args[i] = l[o + 7 + i] & 255;
			q.front = side(b.getShort(o + 12));
			q.back = side(b.getShort(o + 14));
			switch (q.special) {
				case SET_IDENTIFICATION -> {
					q.ids.add(q.args[0] + 256 * q.args[4]);
					q.flags |= q.args[1] << 16;
					q.special = 0;
				}
				case PLANE_ALIGN -> q.ids.add(q.args[2]);
				case SET_PORTAL -> q.ids.add(q.args[1]);
				default -> { }
			}
			lines.add(q);
		}
		b = Wad.le(t);
		for (int o = 0; o + 20 <= t.length; o += 20) {
			MapThing q = new MapThing();
			q.id = b.getShort(o);
			q.x = b.getShort(o + 2);
			q.y = b.getShort(o + 4);
			q.z = b.getShort(o + 6);
			q.angle = b.getShort(o + 8);
			q.type = b.getShort(o + 10);
			int f = b.getShort(o + 12) & 0xffff;
			// Easy covers skills 1 and 2, medium 3, hard 4 and 5; the higher skills follow hard.
			q.skills = ((f & 1) != 0 ? 3 : 0) | ((f & 2) != 0 ? 4 : 0) | ((f & 4) != 0 ? 0xfff8 : 0);
			q.classes = f >> 5 & 7;
			q.ambush = (f & 8) != 0;
			q.dormant = (f & 16) != 0;
			q.single = (f & 0x100) != 0;
			q.translucent = (f & 0x800) != 0;
			q.friend = (f & 0x2000) != 0;
			q.standStill = (f & 0x4000) != 0;
			q.special = t[o + 14] & 255;
			for (int i = 0; i < 5; i++) q.args[i] = t[o + 15 + i] & 255;
			things.add(q);
		}
	}

	private static int side(short s) { return s == -1 ? -1 : s & 0xffff; }

	private static byte[] need(Wad w, String n, String map) {
		byte[] d = w.find(n);
		if (d == null) throw new LoadException("Map " + map + " has no " + n);
		return d;
	}

	private String text;
	private int at;

	private void udmf(String map, byte[] d) {
		text = new String(d, java.nio.charset.StandardCharsets.ISO_8859_1);
		while (skip()) {
			String word = word();
			skip();
			char c = text.charAt(at++);
			if (c == '=') {
				skip();
				String v = value();
				if (word.equals("namespace") && !v.equalsIgnoreCase("zdoom")) throw new LoadException("Map " + map + " uses the unknown namespace " + v);
				continue;
			}
			if (c != '{') throw new LoadException("Map " + map + ": unexpected '" + c + "' at " + at);
			block(word);
		}
		text = null;
	}

	/** Skips spaces and comments; false at the end of the text. */
	private boolean skip() {
		while (at < text.length()) {
			char c = text.charAt(at);
			if (c <= ' ') at++;
			else if (text.startsWith("//", at)) { while (at < text.length() && text.charAt(at) != '\n') at++; }
			else if (text.startsWith("/*", at)) at = text.indexOf("*/", at) + 2;
			else return true;
		}
		return false;
	}

	private String word() {
		int s = at;
		while (Character.isLetterOrDigit(text.charAt(at)) || text.charAt(at) == '_') at++;
		if (s == at) throw new LoadException("Map text: unexpected '" + text.charAt(at) + "' at " + at);
		return text.substring(s, at).toLowerCase(Locale.ROOT);
	}

	private String value() {
		if (text.charAt(at) == '"') {
			int e = text.indexOf('"', at + 1);
			String r = text.substring(at + 1, e);
			at = text.indexOf(';', e) + 1;
			return r;
		}
		int e = text.indexOf(';', at);
		String r = text.substring(at, e).trim();
		at = e + 1;
		return r;
	}

	private void block(String kind) {
		double vx = 0, vy = 0, vf = Double.NaN, vc = Double.NaN;
		RawLine l = new RawLine();
		Side s = new Side(sides.size());
		Sector c = new Sector(sectors.size());
		MapThing t = new MapThing();
		int sector = 0;
		double[] fp = new double[4], cp = new double[4];
		int fpn = 0, cpn = 0;
		double hf = 0, hc = 0;
		while (skip() && text.charAt(at) != '}') {
			String k = word();
			skip();
			if (text.charAt(at++) != '=') throw new LoadException("Map text: '=' expected at " + at);
			skip();
			String v = value();
			boolean known = true;
			switch (kind) {
				case "vertex" -> {
					switch (k) {
						case "x" -> vx = num(v);
						case "y" -> vy = num(v);
						case "zfloor" -> vf = num(v);
						case "zceiling" -> vc = num(v);
						default -> known = false;
					}
				}
				case "linedef" -> {
					switch (k) {
						case "v1" -> l.v1 = Integer.parseInt(v);
						case "v2" -> l.v2 = Integer.parseInt(v);
						case "sidefront" -> l.front = Integer.parseInt(v);
						case "sideback" -> l.back = Integer.parseInt(v);
						case "special" -> l.special = Integer.parseInt(v);
						case "arg0", "arg1", "arg2", "arg3", "arg4" -> l.args[k.charAt(3) - '0'] = Integer.parseInt(v);
						case "id" -> l.ids.add(Integer.parseInt(v));
						case "alpha" -> l.alpha = num(v);
						case "locknumber" -> l.lock = Integer.parseInt(v);
						default -> {
							int f = switch (k) {
								case "blocking" -> Line.BLOCKING;
								case "blockmonsters" -> Line.BLOCK_MONSTERS;
								case "twosided" -> Line.TWO_SIDED;
								case "dontpegtop" -> Line.PEG_TOP;
								case "dontpegbottom" -> Line.PEG_BOTTOM;
								case "secret" -> Line.SECRET;
								case "blocksound" -> Line.BLOCK_SOUND;
								case "dontdraw" -> Line.DONT_DRAW;
								case "mapped" -> Line.MAPPED;
								case "repeatspecial" -> Line.REPEAT;
								case "blockplayers" -> Line.BLOCK_PLAYERS;
								case "blockeverything" -> Line.BLOCK_EVERYTHING;
								case "jumpover" -> Line.RAILING;
								case "blockfloaters" -> Line.BLOCK_FLOATERS;
								case "blockprojectiles" -> Line.BLOCK_PROJECTILE;
								case "blockuse" -> Line.BLOCK_USE;
								case "blocksight" -> Line.BLOCK_SIGHT;
								case "blockhitscan" -> Line.BLOCK_HITSCAN;
								case "blocklandmonsters" -> Line.BLOCK_LAND_MONSTERS;
								default -> 0;
							};
							int a = switch (k) {
								case "playercross" -> Line.CROSS;
								case "playeruse" -> Line.USE;
								case "monstercross" -> Line.MONSTER_CROSS;
								case "impact" -> Line.IMPACT;
								case "missilecross" -> Line.MISSILE_CROSS;
								default -> 0;
							};
							known = f != 0 || a != 0;
							if (v.equalsIgnoreCase("true")) {
								l.flags |= f;
								l.activation |= a;
							}
						}
					}
				}
				case "sidedef" -> {
					int part = k.endsWith("_top") ? Side.TOP : k.endsWith("_mid") ? Side.MID : Side.BOTTOM;
					switch (k) {
						case "sector" -> sector = Integer.parseInt(v);
						case "texturetop" -> s.texture[Side.TOP] = v;
						case "texturemiddle" -> s.texture[Side.MID] = v;
						case "texturebottom" -> s.texture[Side.BOTTOM] = v;
						case "offsetx" -> { for (int i = 0; i < 3; i++) s.offsetX[i] += num(v); }
						case "offsety" -> { for (int i = 0; i < 3; i++) s.offsetY[i] += num(v); }
						case "offsetx_top", "offsetx_mid", "offsetx_bottom" -> s.offsetX[part] += num(v);
						case "offsety_top", "offsety_mid", "offsety_bottom" -> s.offsetY[part] += num(v);
						case "scalex_top", "scalex_mid", "scalex_bottom" -> s.scaleX[part] = num(v);
						case "scaley_top", "scaley_mid", "scaley_bottom" -> s.scaleY[part] = num(v);
						case "light" -> s.light = Integer.parseInt(v);
						case "light_top", "light_mid", "light_bottom" -> s.partLight[part] = Integer.parseInt(v);
						case "clipmidtex" -> s.clipMid = v.equalsIgnoreCase("true");
						default -> known = false;
					}
				}
				case "sector" -> {
					Sector.Surface q = c.surface[k.contains("ceil") ? Sector.CEILING : Sector.FLOOR];
					switch (k) {
						case "heightfloor" -> hf = num(v);
						case "heightceiling" -> hc = num(v);
						case "texturefloor", "textureceiling" -> q.texture = v;
						case "lightlevel" -> c.lightlevel = Integer.parseInt(v);
						case "special" -> c.special = Integer.parseInt(v);
						case "id" -> c.addTag(Integer.parseInt(v));
						case "xpanningfloor", "xpanningceiling" -> q.panX = num(v);
						case "ypanningfloor", "ypanningceiling" -> q.panY = num(v);
						case "xscalefloor", "xscaleceiling" -> q.scaleX = num(v);
						case "yscalefloor", "yscaleceiling" -> q.scaleY = num(v);
						case "rotationfloor", "rotationceiling" -> q.angle = num(v);
						case "lightfloor", "lightceiling" -> q.light = Integer.parseInt(v);
						case "ceilingglowcolor", "floorglowcolor" -> q.glowColor = Integer.parseInt(v);
						case "ceilingglowheight", "floorglowheight" -> q.glowHeight = num(v);
						case "floorplane_a", "floorplane_b", "floorplane_c", "floorplane_d" -> { fp[k.charAt(11) - 'a'] = num(v); fpn |= 1 << k.charAt(11) - 'a'; }
						case "ceilingplane_a", "ceilingplane_b", "ceilingplane_c", "ceilingplane_d" -> { cp[k.charAt(13) - 'a'] = num(v); cpn |= 1 << k.charAt(13) - 'a'; }
						case "lightcolor" -> c.lightColor = Integer.parseInt(v);
						case "fadecolor" -> c.fadeColor = Integer.parseInt(v);
						case "fogdensity" -> c.fogDensity = Math.clamp(Integer.parseInt(v), 0, 510);
						case "gravity" -> c.gravity = num(v);
						case "damageamount" -> c.damageamount = Integer.parseInt(v);
						case "damageinterval" -> c.damageinterval = Math.max(1, Integer.parseInt(v));
						case "damagetype" -> c.damagetype = v;
						case "leakiness" -> c.leakydamage = Integer.parseInt(v);
						case "silent" -> c.silent = v.equalsIgnoreCase("true");
						case "hidden" -> c.hidden = v.equalsIgnoreCase("true");
						case "waterzone" -> c.water = v.equalsIgnoreCase("true");
						// Only matters together with a sector portal, and the maps have none.
						case "portal_ceil_blocksound", "portal_floor_blocksound" -> { }
						default -> known = false;
					}
				}
				case "thing" -> {
					boolean on = v.equalsIgnoreCase("true");
					switch (k) {
						case "x" -> t.x = num(v);
						case "y" -> t.y = num(v);
						case "height" -> t.z = num(v);
						case "angle" -> t.angle = num(v);
						case "pitch" -> t.pitch = num(v);
						case "roll" -> t.roll = num(v);
						case "type" -> t.type = Integer.parseInt(v);
						case "id" -> t.id = Integer.parseInt(v);
						case "special" -> t.special = Integer.parseInt(v);
						case "arg0", "arg1", "arg2", "arg3", "arg4" -> t.args[k.charAt(3) - '0'] = Integer.parseInt(v);
						case "ambush" -> t.ambush = on;
						case "dormant" -> t.dormant = on;
						case "single" -> t.single = on;
						// GZDoom gives "strifeally" the same friendly flag.
						case "friend", "strifeally" -> t.friend |= on;
						case "standing" -> t.standStill = on;
						case "invisible" -> t.invisible = on;
						case "translucent" -> t.translucent = on;
						case "nocount" -> t.noCount = on;
						case "countsecret" -> t.countSecret = on;
						case "fillcolor" -> t.fillColor = Integer.parseInt(v);
						case "renderstyle" -> t.renderStyle = v.toLowerCase(Locale.ROOT);
						case "alpha" -> t.alpha = num(v);
						case "gravity" -> t.gravity = num(v);
						case "health" -> t.health = num(v);
						case "scale" -> t.scaleX = t.scaleY = num(v);
						case "scalex" -> t.scaleX = num(v);
						case "scaley" -> t.scaleY = num(v);
						case "coop", "dm" -> { }
						// The editor wrote raw flag numbers next to the named ones; GZDoom ignores them too.
						case "1", "2", "4", "32", "64", "128", "256", "512", "1024" -> { }
						default -> {
							if (k.startsWith("skill")) { if (on) t.skills |= 1 << Integer.parseInt(k.substring(5)) - 1; }
							else if (k.startsWith("class")) { if (on) t.classes |= 1 << Integer.parseInt(k.substring(5)) - 1; }
							else known = false;
						}
					}
				}
				default -> known = false;
			}
			if (!known) unknown.add(kind + "." + k + " = " + v);
		}
		at++;
		switch (kind) {
			case "vertex" -> {
				Vertex q = new Vertex(vx, vy);
				q.zFloor = vf;
				q.zCeiling = vc;
				vertices.add(q);
			}
			case "linedef" -> lines.add(l);
			case "sidedef" -> {
				sides.add(s);
				sideSectors.add(sector);
			}
			case "sector" -> {
				c.setHeights(hf, hc);
				if (fpn == 15) plane(c.floorplane, fp);
				if (cpn == 15) plane(c.ceilingplane, cp);
				sectors.add(c);
			}
			case "thing" -> things.add(t);
			default -> unknown.add("block " + kind);
		}
	}

	/** Explicit slopes are normalised, and only count when the normal has a vertical part. */
	private static void plane(Plane p, double[] v) {
		double len = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
		if (len == 0 || v[2] == 0) return;
		p.set(v[0] / len, v[1] / len, v[2] / len, v[3] / len);
	}

	private static double num(String v) {
		return Double.parseDouble(v);
	}

	private void build(LevelMap m, byte[] nodes) {
		m.vertices = vertices.toArray(Vertex[]::new);
		m.sectors = sectors.toArray(Sector[]::new);
		m.sides = sides.toArray(Side[]::new);
		m.things = things.toArray(MapThing[]::new);
		List<Line> out = new ArrayList<>();
		for (RawLine r : lines) {
			Vertex a = m.vertices[r.v1], b = m.vertices[r.v2];
			if (a.x == b.x && a.y == b.y) continue;
			Line l = new Line(out.size(), a, b);
			l.flags = r.flags;
			l.activation = r.activation;
			l.special = r.special;
			l.lock = r.lock;
			l.alpha = r.alpha;
			System.arraycopy(r.args, 0, l.args, 0, 5);
			for (int id : r.ids) l.addId(id);
			l.front = ownSide(m, l, r.front < 0 ? 0 : r.front);
			if (r.back >= 0) l.back = ownSide(m, l, r.back);
			if (l.back == null) l.flags &= ~Line.TWO_SIDED;
			l.front.sector.lines.add(l);
			if (l.back != null && l.back.sector != l.front.sector) l.back.sector.lines.add(l);
			out.add(l);
		}
		m.lines = out.toArray(Line[]::new);
		m.sides = sides.toArray(Side[]::new);
		// Like GZDoom: a line without length makes the stored nodes useless.
		if (out.size() == lines.size()) m.bsp = Bsp.read(nodes, m);
		if (m.bsp == null) m.bsp = Bsp.build(m);
	}

	/** Some editors let lines share a side. The game scrolls and retextures sides one by one, so each line gets its own copy. */
	private Side ownSide(LevelMap m, Line l, int index) {
		Side s = sides.get(index);
		if (s.line != null) {
			Side c = new Side(sides.size());
			System.arraycopy(s.texture, 0, c.texture, 0, 3);
			System.arraycopy(s.offsetX, 0, c.offsetX, 0, 3);
			System.arraycopy(s.offsetY, 0, c.offsetY, 0, 3);
			System.arraycopy(s.scaleX, 0, c.scaleX, 0, 3);
			System.arraycopy(s.scaleY, 0, c.scaleY, 0, 3);
			System.arraycopy(s.partLight, 0, c.partLight, 0, 3);
			c.light = s.light;
			c.clipMid = s.clipMid;
			sides.add(c);
			sideSectors.add(sideSectors.get(index));
			s = c;
			index = c.index;
		}
		s.line = l;
		s.sector = m.sectors[sideSectors.get(index)];
		return s;
	}
}
