package pinkvalley.view;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.function.IntPredicate;
import pinkvalley.core.Actor;
import pinkvalley.core.Decals;
import pinkvalley.core.F3DFloor;
import pinkvalley.core.Level;
import pinkvalley.core.PSprite;
import pinkvalley.core.Plane;
import pinkvalley.core.PlayerInfo;
import pinkvalley.core.Sector;
import pinkvalley.core.Side;
import pinkvalley.core.Vec2;
import pinkvalley.loader.Defs;
import pinkvalley.loader.GameData;
import pinkvalley.loader.Lump;
import pinkvalley.loader.Obj;
import pinkvalley.loader.Texture;
import pinkvalley.script.Sprites;

/** Pictures of actors, models, marks on walls and the weapon. Ported from GZDoom's hw_sprites.cpp, models.cpp, hw_decal.cpp and hw_weapon.cpp. */
public final class Things {
	/** Upright pixels are this much taller than wide. */
	static final double STRETCH = 1.2;
	/** At scale 1 no picture reaches further from its thing; the largest is 1244 wide. */
	private static final double NEAR = 1300;
	private static final int NORMAL = 1, FUZZY = 2, SOUL = 3, OPT_FUZZY = 4, STENCIL = 5, TRANSLUCENT = 6, ADD = 7, SHADED = 8, CLEAR_STENCIL = 9, SHADOW = 10, SUBTRACT = 11,
		ADD_STENCIL = 12, ADD_SHADED = 13, MULTIPLY = 14, SOURCE = 17, COLOR_ADD = 18;

	private final Level level;
	private final Looks looks;
	private final Rotations rotations;
	private final GameData data;
	private final Map<Defs.Model, Obj> meshes = new HashMap<>();
	private final Map<Defs.Model, Double> reaches = new HashMap<>();
	private final Map<Actor, Model> models = new WeakHashMap<>();
	private final Map<Decals.Mark, List<Face>> marks = new IdentityHashMap<>();

	private static final class Model {
		double[] key = {};
		int[] corners;
		Skin skin;
	}

	public Things(Level level, Looks looks, Rotations rotations, GameData data) {
		this.level = level;
		this.looks = looks;
		this.rotations = rotations;
		this.data = data;
	}

	private static double mix(double a, double b, double t) { return a + (b - a) * t; }

	/** Light near a glowing floor. */
	private static int glow(Sector s, int light, double x, double y, double z) {
		Sector.Surface f = s.surface[Sector.FLOOR];
		if (f.glowColor <= 0 || f.glowHeight <= 0) return light;
		double d = z - s.floorplane.z(x, y);
		if (d >= f.glowHeight || light >= 255) return light;
		double k = Math.max(0, d / f.glowHeight);
		return (int) (k * light + (255 + light) / 2 * (1 - k));
	}

	private static int tint(int a, int b) {
		int r = 0;
		for (int s = 0; s < 24; s += 8) r |= (a >> s & 255) * (b >> s & 255) / 255 << s;
		return r;
	}

	private static boolean fixedColor(int style) { return style == STENCIL || style == SHADED || style == CLEAR_STENCIL || style == ADD_STENCIL || style == ADD_SHADED; }

	// ---- actors ----

	/** Adds everything seen by a camera: models as finished triangles, the rest as faces. */
	void actors(View v, double t, Consumer<Face> out, Map<Skin, Mesh> solid) {
		double yaw = Math.toRadians(v.yaw()), cos = Math.cos(yaw), sin = Math.sin(yaw);
		boolean steep = Math.abs(v.pitch()) > 45;
		// Wider than any screen: looking up or down shows more to the sides.
		double wide = Math.max(1, Math.tan(Math.toRadians(v.fov() / 2))) * 4;
		for (Actor a : level.actors()) {
			if (a.bDestroyed || a.bINVISIBLE || a.alpha <= 0 && a.renderStyle != NORMAL && a.renderStyle != STENCIL || a.renderStyle == 0 || a == v.camera()) continue;
			boolean own = !a.picnum.equals("-") && !a.picnum.isEmpty();
			if (a.sprite == Sprites.NOTHING && !own) continue;
			double k = a.bDONTINTERPOLATE ? 1 : t, px = mix(a.prev.x(), a.pos.x(), k), py = mix(a.prev.y(), a.pos.y(), k), pz = mix(a.prev.z(), a.pos.z(), k);
			if (v.clip() != null && v.clip().sideOf(px, py) == 1) continue;
			String sprite = Sprites.name(a.sprite);
			Defs.Model model = own ? null : looks.defs.models.get(a.zclass.name + ":" + sprite + (char) ('A' + a.frame));
			double dx = px - v.x(), dy = py - v.y();
			if (!steep) {
				double depth = dx * cos + dy * sin, room = (model == null ? NEAR : reach(model)) * Math.max(Math.abs(a.scale.x()), Math.abs(a.scale.y())) + 64;
				if (depth < -room || Math.abs(dx * sin - dy * cos) > wide * Math.max(depth, 0) + room * (1 + wide)) continue;
			}
			if (model == null && Math.abs(dx) < 2 && Math.abs(dy) < 2 && v.z() >= pz - 2 && v.z() <= pz + a.height + 2 && !a.vel.isZero()) continue;
			if (a.bMISSILE && v.camera() != null && a.target == v.camera() && a.spawnTime == level.totaltime) {
				double clip = Math.clamp(a.speed, a.target.radius, a.target.radius * 2);
				if (a.vel.length() >= a.target.radius / 2 && dx * dx + dy * dy + (pz - v.z()) * (pz - v.z()) < clip * clip) continue;
			}
			Sector s = a.curSector;
			boolean flat = a.bFLATSPRITE, wall = a.bWALLSPRITE;
			double x = px + a.worldOffset.x(), y = py + a.worldOffset.y(), z = pz + a.worldOffset.z() - (flat || wall ? 0 : a.floorClip);
			if (a.bFLOATBOB) z += Math.sin((a.floatBobPhase + level.maptime * a.floatBobFactor + t) * Math.PI / 32) * a.floatBobStrength;
			if (model != null) {
				model(a, model, x, y, z, k, out, solid);
				continue;
			}
			Texture tex;
			boolean mirror = false;
			double angle = a.bINTERPOLATEANGLES ? a.prevAngle + Actor.DeltaAngle(a.prevAngle, a.angle) * k : a.angle;
			if (own) tex = looks.now(looks.textures.find(a.picnum, null), level.maptime + t);
			else {
				Rotations.Frame f = rotations.get(sprite, a.frame);
				if (f == null) continue;
				int r = flat && !a.bSPRITEANGLE ? 0 : Rotations.direction(f, a.bSPRITEANGLE ? a.spriteAngle : Math.toDegrees(Math.atan2(dy, dx)) - (angle + a.spriteRotation), a.bSPRITEFLIP);
				tex = f.texture[r];
				mirror = (f.flip & 1 << r) != 0;
			}
			if (tex == null) continue;
			mirror ^= a.bXFLIP;
			double w = tex.worldWidth(), h = tex.worldHeight(), left = tex.image().left / tex.texelsX(), top = tex.image().top / tex.texelsY();
			if (mirror) left = w - left;
			double sx = a.scale.x(), sy = a.scale.y();
			w *= sx;
			left *= sx;
			h *= sy;
			top *= sy;
			double u1 = mirror ? 1 : 0, u2 = 1 - u1, v1 = a.bYFLIP ? 1 : 0, v2 = 1 - v1;
			Face f = new Face(null, 4);
			if (flat) {
				// Lies on its back, turned by its angle and tilted by its pitch.
				double ry = Math.toRadians(270 - angle), rx = Math.toRadians(-a.pitch), rr = Math.toRadians(-a.roll);
				double[] l = {left, left - w, left - w, left}, d = {-top, -top, h - top, h - top};
				double[] u = {u2, u1, u1, u2}, e = {v1, v1, v2, v2};
				for (int i = 0; i < 4; i++) {
					double qx = l[i] * Math.cos(rr) + d[i] * Math.sin(rr), qz = -l[i] * Math.sin(rr) + d[i] * Math.cos(rr);
					double qy = -qz * Math.sin(rx);
					qz *= Math.cos(rx);
					f.with(x + qx * Math.cos(ry) + qz * Math.sin(ry), y - qx * Math.sin(ry) + qz * Math.cos(ry), z + qy, u[i], e[i]);
				}
			} else {
				double z1 = z + top, z2 = z1 - h;
				if (!wall && sy * h > 0) {
					double lift = lift(a, s, px, py, z2);
					z1 += lift;
					z2 += lift;
				}
				// Points to the left of the picture as the viewer sees it.
				double lx = -sin, ly = cos;
				if (wall) {
					lx = Math.sin(Math.toRadians(angle));
					ly = -Math.cos(Math.toRadians(angle));
				}
				double r = left - w;
				f.with(x + lx * left, y + ly * left, z2, u1, v2).with(x + lx * r, y + ly * r, z2, u2, v2).with(x + lx * r, y + ly * r, z1, u2, v1).with(x + lx * left, y + ly * left, z1, u1, v1);
			}
			if (!style(f, a, tex)) continue;
			light(f, a, s, tex, px, py, pz, out);
		}
	}

	/** GZDoom's gl_spriteclip 1: pictures that would sink into the floor are lifted. */
	private static double lift(Actor a, Sector s, double x, double y, double bottom) {
		if (a.player == null && !a.bISMONSTER && !a.zclass.isA("inventory") || a.bCORPSE && !a.bICECORPSE || a.bFLOATBOB) return 0;
		double floor = s.floorplane.z(a.pos.x(), a.pos.y()) - a.floorClip;
		for (F3DFloor f : s.ffloors) if (!f.is(F3DFloor.THISINSIDE) && f.top.z(x, y) == a.floorZ) {
			floor = a.floorZ;
			break;
		}
		double d = bottom + 1 - floor;
		if (d >= 0 || d <= -10 && (!a.bISMONSTER || a.bNOGRAVITY || a.bCORPSE || d < -18)) return 0;
		return -d;
	}

	/** Skin, color and transparency by the actor's render style. False when nothing shows. */
	private boolean style(Face f, Actor a, Texture tex) {
		int s = a.renderStyle;
		double alpha = s == NORMAL || s == STENCIL ? 1 : s == SOUL ? 0.75 : a.alpha;
		int color = 0xffffff;
		Skin.Style k = switch (s) {
			case ADD, ADD_STENCIL, ADD_SHADED, COLOR_ADD -> Skin.Style.ADD;
			case SUBTRACT -> Skin.Style.SUBTRACT;
			case MULTIPLY -> Skin.Style.MULTIPLY;
			default -> Skin.Style.CLEAR;
		};
		boolean soft = tex != null && looks.soft(tex);
		if (s == FUZZY || s == OPT_FUZZY || s == SHADOW) {
			f.color = 0x333333 | 112 << 24;
			f.bits |= Face.UNLIT;
			f.skin = new Skin(tex, a.translation, Skin.Style.CLEAR, 3);
			return true;
		}
		if (fixedColor(s)) color = a.fillcolor & 0xffffff;
		if (s == SHADED || s == ADD_SHADED) f.bits |= Face.ALPHA_ONLY;
		else if (fixedColor(s)) f.bits |= Face.COLOR_ONLY;
		if (s == SOURCE || k == Skin.Style.CLEAR && alpha >= 1 - 1e-7 && s != SHADED) {
			alpha = 1;
			if (!soft) k = Skin.Style.THING_NEAR;
		}
		if (s == COLOR_ADD || s == ADD && alpha >= 1 - 1e-7 && bright(a, tex) && tex != null && !soft) f.bits |= Face.SQUARED;
		if (soft || s == SHADED || s == ADD_SHADED) f.bits |= Face.SOFT;
		if (alpha <= 0) return false;
		f.color = (int) Math.rint(Math.min(1, alpha) * 255) << 24 | color;
		f.skin = new Skin(tex, a.translation, k, 3);
		return true;
	}

	private boolean bright(Actor a, Texture tex) { return a.bBRIGHT && (tex == null || !looks.defs.brightmaps.containsKey(tex.name)); }

	private static int sectorLight(Sector s) {
		Sector.Surface q = s.surface[Walls.sky(s, Sector.CEILING) ? Sector.CEILING : Sector.FLOOR];
		return q.absoluteLight ? q.light : Walls.clamp(s.lightlevel + q.light);
	}

	private void shade(Face f, int light, int foglevel, int color, Sector fog, boolean unlit) {
		f.color = f.color & 0xff000000 | tint(f.color & 0xffffff, unlit ? 0xffffff : color);
		f.light = unlit ? 1 : light / 255.0;
		if (unlit) f.bits |= Face.UNLIT;
		f.density = Walls.density(level, fog.fadeColor == 0 ? light : foglevel, fog.fadeColor, fog.fogDensity);
		f.fog = f.skin.style() == Skin.Style.ADD ? 0 : fog.fadeColor;
	}

	private void light(Face f, Actor a, Sector s, Texture tex, double x, double y, double z, Consumer<Face> out) {
		boolean full = (f.bits & Face.UNLIT) != 0 || bright(a, tex);
		int fog = Walls.clamp(s.lightlevel);
		if (s.ffloors.isEmpty() || full) {
			shade(f, glow(s, full ? 255 : sectorLight(s), x, y, z), fog, s.lightColor, s, full);
			out.accept(f);
			return;
		}
		List<F3DFloor.Light> l = F3DFloor.lights(s);
		for (int i = 0; i < l.size() && f != null; i++) {
			Face part = f;
			if (i + 1 < l.size()) {
				Plane p = l.get(i + 1).plane();
				part = f.cut(p, true);
				f = f.cut(p, false);
			}
			if (part == null) continue;
			F3DFloor.Light q = l.get(i);
			int light = q.caster() == null ? sectorLight(s) : Walls.clamp(q.source().lightlevel);
			shade(part, glow(s, light, x, y, z), light, q.source().lightColor, q.caster() != null && q.caster().is(F3DFloor.FADEWALLS) && q.source().fadeColor != 0 ? q.source() : s, false);
			out.accept(part);
		}
	}

	// ---- models ----

	/** How far a model reaches from its place at scale 1. */
	private double reach(Defs.Model m) {
		return reaches.computeIfAbsent(m, k -> {
			Obj o = mesh(k);
			if (o == null) return 0.0;
			double far = 0, big = Math.max(Math.abs(k.scale[0]), Math.max(Math.abs(k.scale[1]), Math.abs(k.scale[2])));
			for (int i = 0; i < o.corners.length; i += Obj.STRIDE) far = Math.max(far, Math.hypot(Math.hypot(o.corners[i], o.corners[i + 1]), o.corners[i + 2]));
			return far * big + Math.hypot(Math.hypot(k.offset[0], k.offset[1]), k.offset[2]);
		});
	}

	private Obj mesh(Defs.Model m) {
		return meshes.computeIfAbsent(m, k -> {
			Lump l = data.path(k.mesh.toLowerCase(java.util.Locale.ROOT));
			return l == null ? null : new Obj(l);
		});
	}

	private void model(Actor a, Defs.Model m, double x, double y, double z, double t, Consumer<Face> out, Map<Skin, Mesh> solid) {
		Obj o = mesh(m);
		Texture tex = m.skin == null ? null : looks.textures.find(m.skin, null);
		if (o == null) return;
		Face look = new Face(null, 3);
		if (!style(look, a, tex)) return;
		Sector s = a.curSector;
		int light = sectorLight(s), fog = Walls.clamp(s.lightlevel);
		Sector color = s;
		if (!s.ffloors.isEmpty()) {
			// shortcut: a model gets the light at its feet, cut it at the 3D floors if one is ever seen half in water.
			List<F3DFloor.Light> l = F3DFloor.lights(s);
			F3DFloor.Light q = l.getLast();
			for (int i = 1; i < l.size(); i++) if (l.get(i).plane().z(x, y) <= z + 1) {
				q = l.get(i - 1);
				break;
			}
			if (q.caster() != null) light = Walls.clamp(q.source().lightlevel);
			color = q.source();
		}
		shade(look, glow(s, light, x, y, z), fog, color.lightColor, s, bright(a, null));
		boolean clear = look.skin.style().sorted();
		if (!clear) look.skin = new Skin(tex, a.translation, Skin.Style.THING, 0);
		else look.skin = new Skin(tex, a.translation, look.skin.style(), 0);
		double angle = a.bINTERPOLATEANGLES ? a.prevAngle + Actor.DeltaAngle(a.prevAngle, a.angle) * t : a.angle, pitch = m.actorPitch ? -a.pitch : 0, roll = m.actorRoll ? a.roll : 0;
		double[] key = {x, y, z, angle + a.spriteRotation, pitch, roll, a.scale.x(), a.scale.y(), look.color, look.light, look.density, look.fog, look.bits};
		Model c = models.computeIfAbsent(a, k -> new Model());
		if (!look.skin.equals(c.skin) || !Arrays.equals(key, c.key)) {
			c.skin = look.skin;
			c.key = key;
			double[] mat = place(m, x, y, z, key[3], pitch, roll, a.scale.x(), a.scale.y());
			float[] v = o.corners;
			Mesh r = new Mesh();
			for (int i = 0; i + 3 * Obj.STRIDE <= v.length; i += 3 * Obj.STRIDE) {
				look.n = 0;
				for (int j = 0; j < 3; j++) {
					int p = i + j * Obj.STRIDE;
					double mx = v[p], my = v[p + 1], mz = -v[p + 2];
					look.with(mat[0] * mx + mat[1] * my + mat[2] * mz + mat[3], mat[8] * mx + mat[9] * my + mat[10] * mz + mat[11], mat[4] * mx + mat[5] * my + mat[6] * mz + mat[7], v[p + 3], 1 - v[p + 4]);
				}
				look.into(r);
			}
			c.corners = Arrays.copyOf(r.data, r.size * Mesh.INTS);
		}
		if (!clear) {
			solid.computeIfAbsent(c.skin, k -> new Mesh()).append(c.corners);
			return;
		}
		// See-through models are sorted as one piece.
		Face f = new Face(c.skin, 0);
		f.ready = c.corners;
		f.with3(x, y, z);
		out.accept(f);
	}

	/** Rows of the 3 x 4 matrix from model space to (x, height, y). */
	private static double[] place(Defs.Model m, double x, double y, double z, double angle, double pitch, double roll, double sx, double sy) {
		double[] r = {1, 0, 0, x, 0, 1, 0, z, 0, 0, 1, y};
		double fx = sx * m.scale[0], fy = sx * m.scale[1], fz = sy * m.scale[2];
		rotate(r, -angle, 1);
		rotate(r, pitch, 2);
		rotate(r, -roll, 0);
		scale(r, fx, fz, fy);
		double ox = m.offset[0] / m.scale[0], oy = m.offset[2] / (m.scale[2]), oz = m.offset[1] / m.scale[1];
		for (int i = 0; i < 3; i++) r[4 * i + 3] += r[4 * i] * ox + r[4 * i + 1] * oy + r[4 * i + 2] * oz;
		rotate(r, -m.rollOffset, 0);
		scale(r, 1, 1 / STRETCH, 1);
		return r;
	}

	private static void scale(double[] r, double a, double b, double c) {
		for (int i = 0; i < 3; i++) {
			r[4 * i] *= a;
			r[4 * i + 1] *= b;
			r[4 * i + 2] *= c;
		}
	}

	private static void rotate(double[] r, double degrees, int axis) {
		if (degrees == 0) return;
		double c = Math.cos(Math.toRadians(degrees)), s = Math.sin(Math.toRadians(degrees));
		int p = (axis + 1) % 3, q = (axis + 2) % 3;
		for (int i = 0; i < 3; i++) {
			double a = r[4 * i + p], b = r[4 * i + q];
			r[4 * i + p] = a * c + b * s;
			r[4 * i + q] = b * c - a * s;
		}
	}

	// ---- marks on walls ----

	void marks(World world, IntPredicate moving, Consumer<Face> out) {
		if (marks.size() > 2 * Decals.marks.size() + 64) marks.clear();
		for (Decals.Mark m : Decals.marks) {
			Side s = m.side() == 0 ? m.line().front : m.line().back;
			Defs.Decal d = looks.defs.decals.get(m.kind());
			if (s == null || d == null) continue;
			List<Face> f = marks.get(m);
			if (f == null || moving.test(s.index)) marks.put(m, f = mark(world, m, d, s));
			f.forEach(out);
		}
	}

	private List<Face> mark(World world, Decals.Mark m, Defs.Decal d, Side s) {
		List<Face> r = new ArrayList<>();
		boolean first = m.side() == 0;
		double x1 = first ? m.line().v1.x : m.line().v2.x, y1 = first ? m.line().v1.y : m.line().v2.y, x2 = first ? m.line().v2.x : m.line().v1.x, y2 = first ? m.line().v2.y : m.line().v1.y;
		double length = Math.hypot(x2 - x1, y2 - y1), ux = (x2 - x1) / length, uy = (y2 - y1) / length, at = first ? m.along() : length - m.along();
		int chance = System.identityHashCode(m);
		boolean fx = d.flipX() && (chance & 1) != 0, fy = d.flipY() && (chance & 2) != 0;
		double w = d.texture().worldWidth() * d.scaleX(), h = d.texture().worldHeight() * d.scaleY();
		double left = d.texture().image().left * d.scaleX(), top = d.texture().image().top * d.scaleY();
		double s1 = at - (fx ? w - left : left), z1 = m.z() + (fy ? h - top : top);
		world.faces(s, wall -> {
			if (wall.skin.style() != Skin.Style.SOLID || wall.skin.texture() == null) return;
			// Only the piece of wall that was hit.
			double[] q = new double[2 * wall.n];
			for (int i = 0; i < wall.n; i++) {
				q[2 * i] = (wall.c[i * Face.STEP] - x1) * ux + (wall.c[i * Face.STEP + 1] - y1) * uy;
				q[2 * i + 1] = wall.c[i * Face.STEP + 2];
			}
			for (int i = 0; i < wall.n; i++) if (side(q, i, at, m.z()) < -1) return;
			double[] p = {s1, z1 - h, s1 + w, z1 - h, s1 + w, z1, s1, z1};
			for (int i = 0; i < wall.n && p.length >= 6; i++) p = clip(p, q, i);
			if (p.length < 6) return;
			Face f = new Face(new Skin(d.texture(), 0, Skin.Style.DECAL, 3), p.length / 2);
			for (int i = 0; i < p.length; i += 2) {
				double u = (p[i] - s1) / w, v = (z1 - p[i + 1]) / h;
				f.with(x1 + ux * p[i], y1 + uy * p[i], p[i + 1], fx ? 1 - u : u, fy ? 1 - v : v);
			}
			f.bits |= Face.SOFT;
			f.color = wall.color;
			f.light = wall.light;
			f.fog = wall.fog;
			f.density = wall.density;
			r.add(f);
		});
		return r;
	}

	/** Distance of a point to the inner side of edge i. */
	private static double side(double[] q, int i, double x, double y) {
		int j = (i + 1) % (q.length / 2);
		double ex = q[2 * j] - q[2 * i], ey = q[2 * j + 1] - q[2 * i + 1], l = Math.hypot(ex, ey);
		return l == 0 ? 0 : (ex * (y - q[2 * i + 1]) - ey * (x - q[2 * i])) / l;
	}

	private static double[] clip(double[] p, double[] q, int edge) {
		double[] r = new double[p.length + 4];
		int n = p.length / 2, o = 0;
		for (int i = 0; i < n; i++) {
			int j = (i + 1) % n;
			double a = side(q, edge, p[2 * i], p[2 * i + 1]), b = side(q, edge, p[2 * j], p[2 * j + 1]);
			if (a >= 0) {
				r[o++] = p[2 * i];
				r[o++] = p[2 * i + 1];
			}
			if (a > 0 && b < 0 || a < 0 && b > 0) {
				double t = a / (a - b);
				r[o++] = p[2 * i] + t * (p[2 * j] - p[2 * i]);
				r[o++] = p[2 * i + 1] + t * (p[2 * j + 1] - p[2 * i + 1]);
			}
		}
		return Arrays.copyOf(r, o);
	}

	// ---- weapon ----

	/** One layer of the weapon in pixels of the window: x y of four corners, counter-clockwise from the bottom left. */
	public record Hand(Skin skin, double[] xy, double u1, double u2, int color) {}

	/** A rectangle that needs no camera, for the client's screen coordinates. */
	public static Mesh screen(double[] xy, double u1, double u2, int color) {
		Face f = new Face(null, 4);
		f.bits = Face.UNLIT | Face.SOFT;
		f.color = color;
		for (int i = 0; i < 4; i++) f.with(xy[2 * i], 0, xy[2 * i + 1], i == 0 || i == 3 ? u1 : u2, i < 2 ? 1 : 0);
		Mesh m = new Mesh();
		f.into(m);
		return m;
	}

	public List<Hand> hands(PlayerInfo p, double t, double width, double height) {
		List<Hand> out = new ArrayList<>();
		if (p.mo == null) return out;
		Vec2 bob = p.mo.BobWeapon(t);
		PSprite main = p.FindPSprite(1);
		double wx = main == null ? 0 : main.firstTic ? main.x : mix(main.oldx, main.x, t), wy = main == null ? 0 : main.firstTic ? main.y : mix(main.oldy, main.y, t);
		Sector s = p.mo.curSector;
		int base = Math.clamp(sectorLight(s) + p.extralight * 8, 0, 255);
		double shown = 1 - Math.clamp(36 / 31.0 - base / 255.0 * (63 / 31.0), 0, 1);
		for (PSprite l = p.psprites; l != null; l = l.next) {
			if (l.curState == null || l.iD >= Integer.MAX_VALUE - 2) continue;
			Rotations.Frame f = rotations.get(Sprites.name(l.sprite), l.frame);
			if (f == null || f.texture[0] == null || l.sprite == Sprites.NOTHING) continue;
			Texture tex = f.texture[0];
			double sx = l.firstTic ? l.x : mix(l.oldx, l.x, t), sy = l.firstTic ? l.y : mix(l.oldy, l.y, t);
			if (l.bAddBob) {
				sx += bob.x();
				sy += bob.y();
			}
			if (l.bAddWeapon && l.iD != 1) {
				sx += wx;
				sy += wy;
			}
			double w = tex.worldWidth(), h = tex.worldHeight(), left = tex.image().left / tex.texelsX(), top = tex.image().top / tex.texelsY();
			double scaleX = l.baseScale.x() * (320 / (240 * width / height)) * (width / 320), scale = l.baseScale.y() * height / 240;
			double tx = l.bMirror ? 160 - w - (sx - left) : sx - 160 - left;
			double x1 = tx * scaleX + width / 2, x2 = (tx + w) * scaleX + width / 2;
			double adjust = l.caller == null ? 0 : l.caller.yAdjust;
			double y1 = height / 2 - (100 - sy + top - adjust - (120 / l.baseScale.y() - 100)) * scale, y2 = y1 + h * scale + 1;
			double[] xy = {x1, y2, x2, y2, x2, y1, x1, y1};
			double turn = Math.toRadians(l.bFlip ? -l.rotation : l.rotation), c = Math.cos(turn), n = Math.sin(turn);
			double ax = l.hAlign == 1 ? 0.5 : l.hAlign == 2 ? 1 : 0, ay = l.vAlign == 1 ? 0.5 : l.vAlign == 2 ? 1 : 0;
			if (l.bFlip) ax = 1 - ax;
			double px = l.bFlip ? -l.pivot.x() : l.pivot.x(), py = l.pivot.y();
			double cx = x1 + (x2 - x1) * ax + (l.bPivotPercent ? (x2 - x1) * px : scaleX * px), cy = y1 + (y2 - y1) * ay + (l.bPivotPercent ? (y2 - y1) * py : scale * py);
			for (int i = 0; i < 8; i += 2) {
				double qx = xy[i] - cx, qy = xy[i + 1] - cy;
				xy[i] = cx + l.scale.x() * (qx * c + qy * n);
				xy[i + 1] = cy - l.scale.y() * (qx * n - qy * c);
			}
			boolean flip = (f.flip & 1) != 0 ^ l.bFlip, full = l.curState.bright && !looks.defs.brightmaps.containsKey(tex.name);
			int g = (int) Math.rint(255 * shown), color = full ? 0xffffff : tint(g << 16 | g << 8 | g, s.lightColor);
			double alpha = p.mo.renderStyle == NORMAL ? 1 : p.mo.alpha;
			if (alpha <= 0 || l.scale.x() == 0 || l.scale.y() == 0) continue;
			out.add(new Hand(new Skin(tex, 0, Skin.Style.CLEAR, 3), xy, flip ? 1 : 0, flip ? 0 : 1, (int) Math.rint(alpha * 255) << 24 | color));
		}
		return out;
	}
}
