package pinkvalley.view;

import java.util.List;
import java.util.function.Consumer;
import pinkvalley.core.Bsp;
import pinkvalley.core.F3DFloor;
import pinkvalley.core.Level;
import pinkvalley.core.Line;
import pinkvalley.core.Plane;
import pinkvalley.core.Sector;
import pinkvalley.core.Side;
import pinkvalley.core.Vertex;
import pinkvalley.loader.Texture;

/** Turns walls, floors and ceilings into polygons. Ported from GZDoom's hw_walls.cpp, hw_sky.cpp and hw_flats.cpp. */
final class Walls {
	private static final double FAR = 32768;
	static final String SKY_TEXTURE = "F_SKY1";
	private static final Skin SKY = new Skin(null, 0, Skin.Style.SKY, 0), FOG = new Skin(null, 0, Skin.Style.CLEAR, 0);

	/** A mirror or a line that shows another place. */
	record Gate(Line line, Face face, boolean mirror) {}

	private final Level level;
	private final Looks looks;
	private Consumer<Face> out;
	private Consumer<Gate> gates;

	// The wall being built.
	private Side side;
	private Sector front;
	private double x1, y1, x2, y2, length;
	private int light, rel;
	private boolean foggy;

	Walls(Level level, Looks looks) {
		this.level = level;
		this.looks = looks;
	}

	static int clamp(int light) { return Math.clamp(light, 0, 255); }
	static boolean sky(Sector s, int plane) { return s.surface[plane].texture.equalsIgnoreCase(SKY_TEXTURE); }

	/** Strength of the coloured fog, 0 = none. */
	static int density(Level level, int light, int fade, int sector) {
		if (sector != 0) return sector;
		if (fade == 0) return 0;
		if (level.fogDensity != 0) return level.fogDensity;
		return light < 248 ? Math.clamp(255 - light, 30, 255) : 0;
	}

	private void shade(Face f, int light, int rel, int color, int fade, int fogDensity) {
		f.light = clamp(light + rel) / 255.0;
		f.color = f.color & 0xff000000 | color;
		f.density = density(level, clamp(light), fade, fogDensity);
		f.fog = f.skin.style() == Skin.Style.ADD ? 0 : fade;
	}

	// ---- walls ----

	private static double texZ(Sector s, int plane) { return s.surface[plane].height; }

	private void light(int part) {
		int base = clamp(front.lightlevel);
		rel = foggy ? 0 : side.line.dx == 0 ? 16 : side.line.dy == 0 ? -16 : 0;
		light = clamp(foggy ? base : base + side.light + side.partLight[part]);
		if (base >= 253) rel = 0;
		else if (light - rel > 256) rel = 256 - light + rel;
	}

	/** Size and offset of a texture on one part of a side. */
	private final class Fit {
		final Texture tex;
		final double width, height, scaleX, scaleY, adjust;

		Fit(Texture t, Side s, int part) {
			tex = t;
			double sx = s.scaleX[part], sy = s.scaleY[part];
			scaleX = sx * t.texelsX();
			scaleY = sy * t.texelsY();
			width = sx == 1 ? Math.rint(t.worldWidth()) : Math.ceil(t.image().width / scaleX);
			height = sy == 1 ? Math.rint(t.worldHeight()) : Math.ceil(t.image().height / scaleY);
			adjust = !t.worldPanning ? t.image().width : sx == 1 ? width : t.image().width / Math.abs(sx);
		}

		double x(double o) { return Math.abs(scaleX) == 1 || tex.worldPanning ? o : o / Math.abs(scaleX); }
		double y(double o) { return Math.abs(scaleY) == 1 || tex.worldPanning ? o : o / Math.abs(scaleY); }
	}

	private Face quad(Skin skin, double tl, double tr, double bl, double br, Fit fit, double u, double top) {
		double a = 0, b = 1;
		if (tl <= bl && tr <= br) return null;
		if (tl < bl) a = (bl - tl) / (tr - tl - br + bl);
		else if (tr < br) b = (bl - tl) / (tr - tl - br + bl);
		double[] at = {a, b, b, a}, z = {bl + a * (br - bl), bl + b * (br - bl), tl + b * (tr - tl), tl + a * (tr - tl)};
		Face f = new Face(skin, 4);
		for (int i = 0; i < 4; i++) f.with(x1 + at[i] * (x2 - x1), y1 + at[i] * (y2 - y1), z[i], fit == null ? 0 : (u + at[i] * length) / fit.width, fit == null ? 0 : (top - z[i]) / fit.height);
		return f;
	}

	/** Moves the texture position close to 0 and stops it from repeating where it fits exactly. */
	private static void settle(Face f) {
		double min = 1e9, max = -1e9;
		for (int i = 0; i < f.n; i++) {
			min = Math.min(min, f.c[i * Face.STEP + 4]);
			max = Math.max(max, f.c[i * Face.STEP + 4]);
		}
		double sub = Math.floor(min + 1e-6);
		for (int i = 0; i < f.n; i++) f.c[i * Face.STEP + 4] -= sub;
		if (max - sub <= 1 + 1e-6) f.skin = new Skin(f.skin.texture(), 0, f.skin.style(), 2);
	}

	/** Applies the light zones of 3D floors. */
	private void put(Face f) {
		if (f == null) return;
		if (front.ffloors.isEmpty()) {
			finish(f, light, front, front);
			return;
		}
		List<F3DFloor.Light> l = F3DFloor.lights(front);
		for (int i = 0; i < l.size() && f != null; i++) {
			Face part = f;
			if (i + 1 < l.size()) {
				part = f.cut(l.get(i + 1).plane(), true);
				f = f.cut(l.get(i + 1).plane(), false);
			}
			if (part == null) continue;
			Sector s = l.get(i).source();
			F3DFloor by = l.get(i).caster();
			finish(part, s == side.sector ? light : clamp(s.lightlevel), s, by != null && by.is(F3DFloor.FADEWALLS) && s.fadeColor != 0 ? s : front);
		}
	}

	private void finish(Face f, int light, Sector color, Sector fog) {
		shade(f, light, rel, color.lightColor, fog.fadeColor, fog.fogDensity);
		if (color.lightColor != 0xffffff || light != 255) glow(f, front);
		out.accept(f);
	}

	private static void glow(Face f, Sector s) {
		Sector.Surface c = s.surface[Sector.CEILING], b = s.surface[Sector.FLOOR];
		if (c.glowColor > 0 && c.glowHeight > 0) {
			f.glowTop = s.ceilingplane;
			f.topColor = c.glowColor;
			f.topHeight = c.glowHeight;
		}
		if (b.glowColor > 0 && b.glowHeight > 0) {
			f.glowBottom = s.floorplane;
			f.bottomColor = b.glowColor;
			f.bottomHeight = b.glowHeight;
		}
	}

	private void part(int part, Texture t, boolean peg, double ceilRef, double floorRef, double tl, double tr, double bl, double br, double vOffset) {
		Fit fit = new Fit(t, side, part);
		double top = ceilRef + fit.y(side.offsetY[part]);
		if (peg) top += fit.height - (ceilRef - floorRef) - vOffset;
		Face f = quad(new Skin(t, 0, Skin.Style.SOLID, 0), tl, tr, bl, br, fit, fit.x(side.offsetX[part]), top);
		if (f == null) return;
		f.bits |= Face.OPAQUE;
		if (part == Side.MID && side.line.special == 182 && side == side.line.front) {
			shade(f, light, rel, front.lightColor, front.fadeColor, front.fogDensity);
			gates.accept(new Gate(side.line, f, true));
			return;
		}
		settle(f);
		put(f);
	}

	private void sky(double tl, double tr, double bl, double br) {
		Face f = quad(SKY, tl, tr, bl, br, null, 0, 0);
		if (f != null) out.accept(f);
	}

	/** "around" is the sector a sliding wall is in, or null for normal walls. */
	void side(Side s, Sector around, Consumer<Face> out, Consumer<Gate> gates) {
		this.out = out;
		this.gates = gates;
		side = s;
		Line line = s.line;
		boolean first = line.front == s;
		front = around != null ? around : s.sector;
		Side other = first ? line.back : line.front;
		Sector back = other == null ? null : around != null ? around : other.sector;
		if (front == back && around == null && looks.wall(s.texture[Side.MID]) == null) return;
		Vertex a = first ? line.v1 : line.v2, b = first ? line.v2 : line.v1;
		x1 = a.x;
		y1 = a.y;
		x2 = b.x;
		y2 = b.y;
		length = Math.rint(Math.hypot(line.dx, line.dy));
		foggy = front.fadeColor != 0;
		Plane fc = front.ceilingplane, ff = front.floorplane;
		double fch1 = fc.z(x1, y1), fch2 = fc.z(x2, y2), ffh1 = ff.z(x1, y1), ffh2 = ff.z(x2, y2);
		double crefz = texZ(front, Sector.CEILING), frefz = texZ(front, Sector.FLOOR);
		boolean portal = first && line.portalTarget != null;
		if (back == null || !line.is(Line.TWO_SIDED) && !portal) {
			if (sky(front, Sector.CEILING)) sky(FAR, FAR, fch1, fch2);
			if (sky(front, Sector.FLOOR)) sky(ffh1, ffh2, -FAR, -FAR);
			if (portal) {
				Face f = quad(SKY, fch1, fch2, ffh1, ffh2, null, 0, 0);
				if (f != null) gates.accept(new Gate(line, f, false));
				return;
			}
			light(Side.MID);
			Texture t = looks.wall(s.texture[Side.MID]);
			if (t != null) part(Side.MID, t, line.is(Line.PEG_BOTTOM), crefz, frefz, fch1, fch2, ffh1, ffh2, 0);
			return;
		}
		Plane bc = back.ceilingplane, bf = back.floorplane;
		double bch1 = bc.z(x1, y1), bch2 = bc.z(x2, y2), bfh1 = bf.z(x1, y1), bfh2 = bf.z(x2, y2);
		Texture top = looks.wall(s.texture[Side.TOP]), mid = looks.wall(s.texture[Side.MID]), low = looks.wall(s.texture[Side.BOTTOM]);
		skyTop(back, line, bch1, bch2, bfh1, bfh2, fch1, fch2, mid, low);
		if (sky(front, Sector.FLOOR)) {
			boolean open = low == null && sky(back, Sector.FLOOR) && (bch1 > bfh1 || bch2 > bfh2);
			if (!open) {
				if (low != null || !sky(back, Sector.FLOOR)) sky(ffh1, ffh2, -FAR, -FAR);
				else sky(bfh1, bfh2, -FAR, -FAR);
			}
		}
		boolean bothSky = sky(front, Sector.CEILING) && sky(back, Sector.CEILING);
		if (!bothSky) {
			double b1 = bch1, b2 = bch2;
			if ((!sky(front, Sector.FLOOR) || !sky(back, Sector.FLOOR)) && ffh1 > bch1 && ffh2 > bch2) {
				b1 = ffh1;
				b2 = ffh2;
			}
			if (b1 < fch1 || b2 < fch2) {
				light(Side.TOP);
				Texture t = top;
				if (t == null && around == null && (fc.sloped() || bc.sloped()) && !sky(front, Sector.CEILING) && !sky(back, Sector.CEILING)) t = looks.flat(front.surface[Sector.CEILING].texture);
				if (t != null) part(Side.TOP, t, !line.is(Line.PEG_TOP), crefz, texZ(back, Sector.CEILING), fch1, fch2, b1, b2, 0);
				else if (around == null) flood(back, Sector.CEILING, fch1, fch2, b1, b2);
			}
		}
		if (portal) {
			Face f = quad(SKY, bch1, bch2, bfh1, bfh2, null, 0, 0);
			if (f != null) gates.accept(new Gate(line, f, false));
			if (mid != null && other != null) middle(line, back, mid, top, low, false, fch1, fch2, ffh1, ffh2, bch1, bch2, bfh1, bfh2);
		} else {
			boolean fog = fogWall(back);
			if (mid != null || fog) middle(line, back, mid, top, low, fog, fch1, fch2, ffh1, ffh2, bch1, bch2, bfh1, bfh2);
			if (!back.ffloors.isEmpty() || !front.ffloors.isEmpty()) {
				light(Side.TOP);
				blocks(back, fch1, fch2, ffh1, ffh2, bch1, bch2, bfh1, bfh2);
			}
		}
		if (fch1 < bfh1 && fch2 < bfh2) {
			bfh1 = fch1;
			bfh2 = fch2;
		}
		if (bfh1 > ffh1 || bfh2 > ffh2) {
			light(Side.BOTTOM);
			Texture t = low;
			if (t != null) part(Side.BOTTOM, t, line.is(Line.PEG_BOTTOM), texZ(back, Sector.FLOOR), frefz, bfh1, bfh2, ffh1, ffh2, frefz - (bothSky ? texZ(back, Sector.CEILING) : crefz));
			else if (around == null && (ff.sloped() || bf.sloped()) && !sky(front, Sector.FLOOR) && !sky(back, Sector.FLOOR) && (t = looks.flat(front.surface[Sector.FLOOR].texture)) != null)
				part(Side.BOTTOM, t, line.is(Line.PEG_BOTTOM), texZ(back, Sector.FLOOR), frefz, bfh1, bfh2, ffh1, ffh2, frefz - crefz);
			else if (around == null) flood(back, Sector.FLOOR, bfh1, bfh2, ffh1, ffh2);
		}
	}

	// ---- walls without a texture, ported from hw_renderhacks.cpp ----

	/** Shows the neighbour's floor or ceiling through a step that has no texture. */
	private void flood(Sector back, int p, double tl, double tr, double bl, double br) {
		if (sky(back, p)) return;
		double z = texZ(back, p);
		if (z == missing(front, p) && covered(front, p, z)) return;
		Sector.Surface q = back.surface[p];
		Face f = quad(new Skin(looks.flat(q.texture), 0, Skin.Style.SOLID, 0), tl, tr, bl, br, null, 0, 0);
		if (f == null) return;
		f.bits |= Face.OPAQUE | Face.FLOOD;
		f.flood = z;
		shade(f, q.absoluteLight ? q.light : clamp(back.lightlevel + q.light), 0, back.lightColor, back.fadeColor, back.fogDensity);
		out.accept(f);
	}

	/** Whether a side has a step towards the other room and no texture for it. */
	private boolean bare(Side s, Sector other, int p) { return looks.wall(s.texture[p == Sector.FLOOR ? Side.BOTTOM : Side.TOP]) == null && !sky(other, p); }

	/** Whether the plane "a" is further into the room than "b": a higher floor or a lower ceiling. */
	private static boolean inside(int p, double a, double b) { return p == Sector.FLOOR ? a > b : a < b; }

	/** The innermost neighbouring floor or ceiling next to a step without texture, or NaN. */
	private double missing(Sector s, int p) {
		double best = Double.NaN;
		for (Line l : s.lines) if (l.back != null && l.front.sector != l.back.sector) {
			Side mine = l.front.sector == s ? l.front : l.back;
			Sector o = (mine == l.front ? l.back : l.front).sector;
			if (inside(p, texZ(o, p), texZ(s, p)) && bare(mine, o, p) && (Double.isNaN(best) || inside(p, texZ(o, p), best))) best = texZ(o, p);
		}
		return best;
	}

	/** DoOneSectorLower and DoOneSectorUpper: the hole is closed all around by rooms of the height "z", so it gets a lid there. */
	private boolean covered(Sector s, int p, double z) {
		java.util.Set<Sector> seen = new java.util.HashSet<>(List.of(s));
		java.util.ArrayDeque<Sector> open = new java.util.ArrayDeque<>(seen);
		while (!open.isEmpty()) {
			Sector x = open.pop();
			for (Line l : x.lines) {
				if (l.back == null) return false;
				Side mine = l.front.sector == x ? l.front : l.back;
				Sector o = (mine == l.front ? l.back : l.front).sector;
				if (o == x || seen.contains(o)) continue;
				if (o.plane(p).sloped() || inside(p, texZ(o, p), z)) return false;
				if (texZ(o, p) == z) {
					if (looks.wall(mine.texture[p == Sector.FLOOR ? Side.BOTTOM : Side.TOP]) != null) return false;
					continue;
				}
				seen.add(o);
				open.add(o);
			}
		}
		return true;
	}

	/** The lids that "covered" finds for a room: per plane the neighbour it comes from, or null. */
	Sector[] lids(Sector s) {
		Sector[] r = new Sector[2];
		for (int p = 0; p < 2; p++) {
			// shortcut: a room inside a deeper hole only gets a lid when it has such a step itself, follow the whole hole if a picture ever shows one.
			double z = missing(s, p);
			if (Double.isNaN(z) || !covered(s, p, z)) continue;
			for (Line l : s.lines) if (l.back != null) for (Sector o : new Sector[] {l.front.sector, l.back.sector}) if (o != s && texZ(o, p) == z) r[p] = o;
		}
		return r;
	}

	void lid(Bsp.Leaf leaf, Sector from, int p, Consumer<Face> out) {
		this.out = out;
		Sector.Surface q = from.surface[p];
		flat(leaf, from.plane(p), q, p == Sector.FLOOR, q.absoluteLight ? q.light : clamp(from.lightlevel + q.light), from.lightColor, from, null);
	}

	private void skyTop(Sector back, Line line, double bch1, double bch2, double bfh1, double bfh2, double fch1, double fch2, Texture mid, Texture low) {
		if (!sky(front, Sector.CEILING)) return;
		if (!sky(back, Sector.CEILING)) {
			sky(FAR, FAR, fch1, fch2);
			return;
		}
		if (bch1 > bfh1 || bch2 > bfh2) return;
		// Fences and trees drawn as a closed sector with a texture sticking out of it.
		if (!back.floorplane.sloped() && !front.floorplane.sloped() && texZ(back, Sector.FLOOR) == texZ(front, Sector.FLOOR) + 1) {
			if (low == null) return;
			if (mid != null && !line.is(Line.PEG_TOP) && side.offsetY[Side.MID] > 0) {
				double z = bch2 + side.offsetY[Side.MID];
				sky(FAR, FAR, z, z);
				return;
			}
		}
		sky(FAR, FAR, bch1, bch2);
	}

	private boolean fogWall(Sector back) {
		if (front == back || front.fadeColor == 0) return false;
		if (level.fogDensity == 0 && front.lightlevel >= 248) return false;
		if (back.fadeColor != 0 && (level.fogDensity != 0 || back.lightlevel < 248)) return false;
		return !sky(front, Sector.CEILING) || !sky(back, Sector.CEILING);
	}

	private void middle(Line line, Sector back, Texture t, Texture top, Texture low, boolean fog, double fch1, double fch2, double ffh1, double ffh2, double bch1, double bch2, double bfh1, double bfh2) {
		light(Side.MID);
		boolean wrap = line.is(Line.WRAP_MIDTEX);
		Fit fit = t == null ? null : new Fit(t, side, Side.MID);
		double texTop = 0, texBottom = 0;
		if (fit != null) {
			double row = fit.y(side.offsetY[Side.MID]);
			if (line.is(Line.PEG_BOTTOM)) {
				texBottom = Math.max(texZ(front, Sector.FLOOR), texZ(back, Sector.FLOOR)) + row;
				texTop = texBottom + fit.height;
			} else {
				texTop = Math.min(texZ(front, Sector.CEILING), texZ(back, Sector.CEILING)) + row;
				texBottom = texTop - fit.height;
			}
		}
		double tl, tr, bl, br;
		if (front != back || fog || wrap) {
			if (top == null) {
				if (sky(front, Sector.CEILING) && sky(back, Sector.CEILING) && !wrap) tl = tr = texTop;
				else {
					tl = Math.max(bch1, fch1);
					tr = Math.max(bch2, fch2);
				}
			} else if ((bch1 > fch1 || bch2 > fch2) && (!sky(front, Sector.CEILING) || sky(back, Sector.CEILING))) {
				tl = bch1;
				tr = bch2;
			} else {
				tl = Math.min(bch1, fch1);
				tr = Math.min(bch2, fch2);
			}
			if (low == null) {
				bl = Math.min(bfh1, ffh1);
				br = Math.min(bfh2, ffh2);
			} else if (bfh1 < ffh1 || bfh2 < ffh2) {
				bl = bfh1;
				br = bfh2;
			} else {
				bl = Math.max(bfh1, ffh1);
				br = Math.max(bfh2, ffh2);
			}
			if (!fog && !wrap) {
				if (texTop < tl && texTop < tr) tl = tr = texTop;
				if (texBottom > bl && texBottom > br) bl = br = texBottom;
			}
		} else {
			tl = tr = texTop;
			bl = br = texBottom;
		}
		if (fog) {
			Face f = quad(FOG, tl, tr, bl, br, null, 0, 0);
			if (f != null) {
				f.bits |= Face.FOG_WALL;
				put(f);
			}
		}
		if (t == null || line.alpha == 0) return;
		double o = side.offsetX[Side.MID];
		o = fit.x(o - Math.floor(o / fit.adjust) * fit.adjust);
		boolean soft = looks.soft(t), clear = line.alpha < 1 || soft;
		int right = (int) o + (int) length, clamp = (o == 0 && right <= fit.width || right == fit.width ? 1 : 0) | (wrap ? 0 : 2);
		Face f = quad(new Skin(t, 0, line.is(Line.ADD_TRANS) ? Skin.Style.ADD : clear ? Skin.Style.CLEAR : Skin.Style.SOLID, clamp), tl, tr, bl, br, fit, o, texTop);
		if (f == null) return;
		if (soft) f.bits |= Face.SOFT;
		f.color = (int) Math.rint(Math.clamp(line.alpha, 0, 1) * 255) << 24;
		put(f);
	}

	// ---- sides of 3D floors ----

	private void block(F3DFloor r, double tl, double tr, double bl, double br) {
		boolean clear = r.is(F3DFloor.TRANSLUCENT | F3DFloor.ADDITIVETRANS | F3DFloor.FOG);
		Skin.Style style = r.is(F3DFloor.ADDITIVETRANS) ? Skin.Style.ADD : clear ? Skin.Style.CLEAR : Skin.Style.SOLID;
		if (r.is(F3DFloor.FOG)) {
			Sector s = planeLight(r.target, r.top, true).source();
			Face f = quad(new Skin(null, 0, style, 0), tl, tr, bl, br, null, 0, 0);
			if (f == null) return;
			f.color = r.alpha << 24;
			shade(f, clamp(s.lightlevel), 0, s.fadeColor, 0, 0);
			out.accept(f);
			return;
		}
		Side m = r.master.front;
		boolean up = r.is(F3DFloor.UPPERTEXTURE), lo = r.is(F3DFloor.LOWERTEXTURE);
		int part = up ? Side.TOP : lo ? Side.BOTTOM : Side.MID;
		Side from = up || lo ? side : m;
		Texture t = looks.wall(from.texture[part]);
		if (t == null) return;
		Fit fit = new Fit(t, from, part);
		double u = (up || lo ? 0 : fit.x(m.offsetX[Side.MID])) + fit.x(side.offsetX[Side.MID]);
		double z = (up || lo ? 0 : fit.y(m.offsetY[Side.MID])) + fit.y(side.offsetY[Side.MID]) + r.topSurface.height;
		Face f = quad(new Skin(t, 0, style, 0), tl, tr, bl, br, fit, u, z);
		if (f == null) return;
		settle(f);
		if (clear) f.color = r.alpha << 24;
		if (clear && looks.soft(t)) f.bits |= Face.SOFT;
		put(f);
	}

	private void inverse(double tl, double tr, double bl, double br) {
		for (F3DFloor r : front.ffloors) {
			if (r.is(F3DFloor.THISINSIDE) || !r.is(F3DFloor.EXISTS) || !r.is(F3DFloor.RENDERSIDES) || !r.is(F3DFloor.INVERTSIDES | F3DFloor.ALLSIDES)) continue;
			double t1 = r.top.z(x1, y1), t2 = r.top.z(x2, y2), b1 = r.bottom.z(x1, y1), b2 = r.bottom.z(x2, y2);
			if (b1 > tl && b2 > tr) continue;
			if (t1 > tl && t2 > tr) { t1 = tl; t2 = tr; }
			if (b1 < bl && b2 < br) { b1 = bl; b2 = br; }
			if (t1 < b1 || t2 < b2) continue;
			block(r, t1, t2, b1, b2);
			tl = b1;
			tr = b2;
			if (tl <= bl && tr <= br) return;
		}
	}

	private void clipped(F3DFloor b, double tl, double tr, double bl, double br) {
		int kind = F3DFloor.SWIMMABLE | F3DFloor.TRANSLUCENT;
		for (F3DFloor r : front.ffloors) {
			if (r.is(F3DFloor.THISINSIDE) || !r.is(F3DFloor.EXISTS) || !r.is(F3DFloor.RENDERSIDES) || (r.flags & kind) != (b.flags & kind)) continue;
			double t1 = r.top.z(x1, y1), t2 = r.top.z(x2, y2);
			if (t1 < bl && t2 < br) break;
			double b1 = r.bottom.z(x1, y1), b2 = r.bottom.z(x2, y2);
			if (b1 > tl && b2 > tr) continue;
			if (t1 >= tl && t2 >= tr) {
				if (b1 <= bl && b2 <= br) return;
				if (b1 > bl && b2 > br) {
					tl = b1;
					tr = b2;
				}
			} else if (t1 <= tl && t2 <= tr) {
				block(b, tl, tr, t1, t2);
				if (b1 <= bl && b2 <= br) return;
				tl = b1;
				tr = b2;
			}
		}
		block(b, tl, tr, bl, br);
	}

	private void blocks(Sector back, double fch1, double fch2, double ffh1, double ffh2, double bch1, double bch2, double bfh1, double bfh2) {
		boolean lowFront = fch1 < bch1 && fch2 < bch2, highFront = ffh1 > bfh1 && ffh2 > bfh2, some = false;
		double tl = lowFront ? fch1 : bch1, tr = lowFront ? fch2 : bch2, bl = highFront ? ffh1 : bfh1, br = highFront ? ffh2 : bfh2;
		for (F3DFloor r : back.ffloors) {
			if (r.is(F3DFloor.THISINSIDE) || !r.is(F3DFloor.EXISTS) || !r.is(F3DFloor.RENDERSIDES) || r.is(F3DFloor.INVERTSIDES)) continue;
			double t1 = r.top.z(x1, y1), t2 = r.top.z(x2, y2), b1 = r.bottom.z(x1, y1), b2 = r.bottom.z(x2, y2);
			if (b1 > tl && b2 > tr && !some) continue;
			if (t1 > tl && t2 > tr) { t1 = tl; t2 = tr; }
			if (tl > t1 && tr > t2) inverse(tl, tr, t1, t2);
			if (r.is(F3DFloor.SWIMMABLE | F3DFloor.TRANSLUCENT)) clipped(r, t1, t2, b1, b2);
			else block(r, t1, t2, b1, b2);
			tl = b1;
			tr = b2;
			some = true;
			if (tl <= bl && tr <= br) return;
		}
		if (!front.ffloors.isEmpty() && (tl > bl || tr > br)) inverse(tl, tr, bl, br);
	}

	// ---- floors and ceilings ----

	/** Light zone a plane is seen in. */
	static F3DFloor.Light planeLight(Sector s, Plane p, boolean under) {
		List<F3DFloor.Light> l = F3DFloor.lights(s);
		double cx = s.centerspot.x(), cy = s.centerspot.y(), z = p.z(cx, cy) - (under ? 1 / 65536.0 : 0);
		for (int i = 1; i < l.size(); i++) if (l.get(i).plane().z(cx, cy) <= z) return l.get(i - 1);
		return l.getLast();
	}

	void leaf(Bsp.Leaf leaf, Consumer<Face> out) {
		this.out = out;
		Sector s = leaf.sector;
		for (int p = 0; p < 2; p++) {
			if (sky(s, p)) continue;
			Sector.Surface q = s.surface[p];
			int light = q.absoluteLight ? q.light : clamp(s.lightlevel + q.light);
			Sector color = s, fog = s;
			if (!s.ffloors.isEmpty()) {
				F3DFloor.Light l = planeLight(s, s.plane(p), p == Sector.CEILING);
				color = l.source();
				if (!q.absoluteLight && color != s) light = clamp(color.lightlevel);
				if (l.caster() != null && l.caster().is(F3DFloor.FADEWALLS) && color.fadeColor != 0) fog = color;
			}
			flat(leaf, s.plane(p), q, p == Sector.FLOOR, light, color.lightColor, fog, null);
		}
		if (s.ffloors.isEmpty()) return;
		double cx = s.centerspot.x(), cy = s.centerspot.y(), last = s.ceilingplane.z(cx, cy);
		for (F3DFloor r : s.ffloors) {
			if ((r.flags & (F3DFloor.EXISTS | F3DFloor.RENDERPLANES | F3DFloor.THISINSIDE)) != (F3DFloor.EXISTS | F3DFloor.RENDERPLANES)) continue;
			if (!r.topCopied && r.is(F3DFloor.INVERTPLANES | F3DFloor.BOTHPLANES)) {
				double z = r.top.z(cx, cy);
				if (z < last) {
					floor3d(leaf, r, true, false, r.is(F3DFloor.FOG));
					last = z;
				}
			}
			if (!r.bottomCopied && !r.is(F3DFloor.INVERTPLANES)) {
				double z = r.bottom.z(cx, cy);
				if (z < last) {
					floor3d(leaf, r, false, false, !r.is(F3DFloor.FOG));
					last = z + (r.alpha < 255 ? 1 / 65536.0 : 0);
				}
			}
		}
		last = s.floorplane.z(cx, cy);
		for (F3DFloor r : s.ffloors.reversed()) {
			if ((r.flags & (F3DFloor.EXISTS | F3DFloor.RENDERPLANES | F3DFloor.THISINSIDE)) != (F3DFloor.EXISTS | F3DFloor.RENDERPLANES)) continue;
			if (!r.bottomCopied && r.is(F3DFloor.INVERTPLANES | F3DFloor.BOTHPLANES)) {
				double z = r.bottom.z(cx, cy);
				if (z > last || r.is(F3DFloor.FIX)) {
					floor3d(leaf, r, false, true, !r.is(F3DFloor.FOG));
					last = z;
				}
			}
			if (!r.topCopied && !r.is(F3DFloor.INVERTPLANES)) {
				double z = r.top.z(cx, cy);
				if (z > last) {
					floor3d(leaf, r, true, true, r.is(F3DFloor.FOG));
					last = z - (r.alpha < 255 ? 1 / 65536.0 : 0);
				}
			}
		}
	}

	private void floor3d(Bsp.Leaf leaf, F3DFloor r, boolean top, boolean up, boolean under) {
		Plane p = top ? r.top : r.bottom;
		F3DFloor.Light l = planeLight(leaf.sector, p, under);
		Sector color = l.source(), fog = l.caster() != null && l.caster().is(F3DFloor.FADEWALLS) && color.fadeColor != 0 ? color : leaf.sector;
		int light = clamp(color.lightlevel);
		if (r.is(F3DFloor.FIX) && !top && up) {
			light = clamp(r.model.lightlevel);
			color = fog = r.model;
		}
		flat(leaf, p, top ? r.topSurface : r.bottomSurface, up, light, r.is(F3DFloor.FOG) ? color.fadeColor : color.lightColor, fog, r);
	}

	private void flat(Bsp.Leaf leaf, Plane p, Sector.Surface q, boolean up, int light, int color, Sector fog, F3DFloor r) {
		boolean mist = r != null && r.is(F3DFloor.FOG);
		Texture t = mist ? null : looks.flat(q.texture);
		if (t == null && !mist) return;
		boolean add = r != null && r.is(F3DFloor.ADDITIVETRANS), clear = add || mist || r != null && r.alpha < 255;
		double[] o = leaf.outline;
		int n = o.length / 2;
		if (n < 3) return;
		double area = 0;
		for (int i = 0; i < n; i++) {
			int j = (i + 1) % n;
			area += o[2 * i] * o[2 * j + 1] - o[2 * j] * o[2 * i + 1];
		}
		Face f = new Face(new Skin(t, 0, add ? Skin.Style.ADD : clear ? Skin.Style.CLEAR : Skin.Style.SOLID, 0), n);
		double w = mist ? 64 : t.worldWidth(), h = mist ? 64 : t.worldHeight(), a = Math.toRadians(-q.angle), cos = Math.cos(a), sin = Math.sin(a);
		for (int k = 0; k < n; k++) {
			int i = area > 0 == up ? k : n - 1 - k;
			double x = o[2 * i], y = o[2 * i + 1];
			f.with(x, y, p.z(x, y), q.scaleX * ((x * cos + y * sin + q.panX) / w), q.scaleY * ((x * sin - y * cos + q.panY) / h));
		}
		if (clear) f.color = r.alpha << 24;
		else f.bits |= Face.OPAQUE;
		if (clear && t != null && looks.soft(t)) f.bits |= Face.SOFT;
		if (looks.defs.warped.contains(t)) f.bits |= Face.WARP;
		shade(f, light, 0, color, mist ? 0 : fog.fadeColor, mist ? 0 : fog.fogDensity);
		out.accept(f);
	}
}
