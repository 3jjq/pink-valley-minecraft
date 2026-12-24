package pinkvalley.core;

import java.util.List;
import java.util.function.Predicate;

/** Follows a straight line through the level until it hits something. Ported from GZDoom's p_trace.cpp. */
final class Trace {
	/** Numbers as the scripts know them. */
	static final int NOTHING = 0, FLOOR = 1, CEILING = 2, WALL = 3, ACTOR = 4, SKY = 6;
	static final int UPPER = 0, MIDDLE = 1, LOWER = 2, FFLOOR = 3;
	private static final double EPSILON = 1 / 65536.0;

	// What to do.
	private final Level level;
	private Vec3 start, dir;
	private final double max;
	/** Line flags that stop it. */
	int walls;
	Actor ignore;
	/** Which actors can be hit, null = none. */
	Predicate<Actor> things;
	/** Actors that are flown through although they could be hit. */
	Predicate<Actor> skip = a -> false;
	/** Sets off lines that react to shots. */
	boolean impact;
	/** The sky counts as a hit. */
	boolean sky;

	// What it found.
	int hit, side, tier;
	Vec3 pos;
	double distance;
	Line line;
	F3DFloor ffloor;
	Actor actor;
	Sector sector;
	String texture = "-";
	boolean throughPortal;
	/** Where it touches the actor "skip" is asked about. */
	Vec3 probe;

	private Plane floor, ceiling;
	private String floorpic, ceilingpic;
	private double entered, startFrac;
	private boolean inShootThrough = true;

	Trace(Level level, Vec3 start, Sector sector, Vec3 dir, double max) {
		this.level = level;
		this.start = pos = start;
		this.sector = sector;
		this.dir = dir;
		this.max = max;
	}

	static Vec3 direction(double angle, double pitch) {
		double c = pinkvalley.script.Rt.cos(pitch);
		return new Vec3(c * pinkvalley.script.Rt.cos(angle), c * pinkvalley.script.Rt.sin(angle), -pinkvalley.script.Rt.sin(pitch));
	}

	Vec3 dir() { return dir; }
	/** Direction it flew in at the end. */
	double angle() { return dir.xy().angle(); }

	private void enter(Sector s) {
		sector = s;
		floor = s.floorplane;
		ceiling = s.ceilingplane;
		floorpic = s.surface[0].texture;
		ceilingpic = s.surface[1].texture;
	}

	/** Narrows the sector it begins in to the space between 3D floors. */
	private void startFloors() {
		enter(sector);
		Vec3 p = start.plus(dir.times(max * startFrac));
		double bf = floor.z(p.x(), p.y()), bc = ceiling.z(p.x(), p.y());
		for (F3DFloor r : sector.ffloors) {
			if (!r.is(F3DFloor.EXISTS) || r.is(F3DFloor.SHOOTTHROUGH)) continue;
			double b = r.bottom.z(p.x(), p.y()), t = r.top.z(p.x(), p.y());
			if (p.z() > t) {
				if (bf < t) { floor = r.top; floorpic = r.topSurface.texture; bf = t; }
			} else if (p.z() < b) {
				if (bc > b) { ceiling = r.bottom; ceilingpic = r.bottomSurface.texture; bc = b; }
			} else {
				if (bf < b) { floor = r.bottom; floorpic = r.bottomSurface.texture; bf = b; }
				if (bc > t) { ceiling = r.top; ceilingpic = r.topSurface.texture; bc = t; }
				inShootThrough = false;
			}
		}
	}

	private boolean plane(Plane p) {
		double den = p.a * dir.x() + p.b * dir.y() + p.c * dir.z();
		if (den == 0) return false;
		double d = -(p.a * start.x() + p.b * start.y() + p.c * start.z() + p.d) / den;
		if (d <= entered || d >= max) return false;
		pos = start.plus(dir.times(d));
		distance = d;
		return true;
	}

	/** True when something was hit. */
	boolean run() {
		pos = Vec3.ZERO;
		startFloors();
		boolean again;
		do {
			again = false;
			List<Traverse.Cross> path = Traverse.path(level, start.x(), start.y(), dir.x() * max, dir.y() * max, startFrac, things != null);
			for (Traverse.Cross c : path) {
				double d = max * c.frac();
				Vec3 p = start.plus(dir.times(d));
				if (c.line() == null) {
					if (c.thing() != ignore && !c.thing().bDestroyed && things.test(c.thing()) && !thing(c.thing(), d, p)) break;
					continue;
				}
				Line l = c.line();
				if (l.passable() && l.sideOf(start.x(), start.y()) == 0 && (l.back == null || p.z() >= l.back.sector.floorplane.z(p.x(), p.y()) && p.z() <= l.back.sector.ceilingplane.z(p.x(), p.y()))) {
					startFrac = c.frac() + EPSILON;
					entered = max * startFrac;
					start = Portal.move(l, start.xy()).at(start.z() + Portal.rise(l));
					dir = dir.withXy(Actor.RotateVector(dir.xy(), Portal.turn(l)));
					Vec3 in = start.plus(dir.times(entered));
					sector = level.sectorAt(in.x(), in.y());
					inShootThrough = throughPortal = true;
					startFloors();
					again = true;
					break;
				}
				if (!line(l, d, p)) break;
			}
		} while (again);
		if (hit == NOTHING) {
			if (plane(floor)) { hit = FLOOR; texture = floorpic; }
			else if (plane(ceiling)) { hit = CEILING; texture = ceilingpic; }
		}
		if (hit == NOTHING) {
			pos = start.plus(dir.times(max));
			distance = max;
		} else if (hit == FLOOR || hit == CEILING) {
			double own = sector.plane(hit - 1).z(pos.x(), pos.y());
			for (F3DFloor r : sector.ffloors) {
				if (!r.is(F3DFloor.EXISTS)) continue;
				double z = (hit == FLOOR ? r.top : r.bottom).z(pos.x(), pos.y());
				if (Math.abs(z - own) < EPSILON || Math.abs(z - pos.z()) > EPSILON) continue;
				ffloor = r;
				break;
			}
		}
		if (hit == NOTHING) return false;
		if (isSky()) {
			hit = sky ? SKY : NOTHING;
			return sky;
		}
		return true;
	}

	private boolean isSky() {
		if (hit == FLOOR || hit == CEILING) return texture.equalsIgnoreCase(Globals.skyflatnum);
		return hit == WALL && tier == UPPER && line.back != null && line.front.sector.surface[1].texture.equalsIgnoreCase(Globals.skyflatnum) && line.back.sector.surface[1].texture.equalsIgnoreCase(Globals.skyflatnum);
	}

	/** True when it goes on behind the line. */
	private boolean line(Line l, double d, Vec3 p) {
		int s;
		if (l.front.sector == sector) s = 0;
		else if (l.back != null && l.back.sector == sector) s = 1;
		else {
			s = l.back == null ? 0 : l.sideOf(start.x(), start.y());
			enter(s == 0 ? l.front.sector : l.back.sector);
		}
		Sector next = !l.is(Line.TWO_SIDED) || l.back == null ? null : s == 0 ? l.back.sector : l.front.sector;
		double x = p.x(), y = p.y(), z = p.z(), bf = 0, bc = 0;
		Plane nf = null, nc = null;
		String nfp = null, ncp = null;
		if (next != null) {
			nf = next.floorplane;
			nc = next.ceilingplane;
			nfp = next.surface[0].texture;
			ncp = next.surface[1].texture;
			bf = nf.z(x, y);
			bc = nc.z(x, y);
		}
		if (z <= floor.z(x, y)) { hit = FLOOR; texture = floorpic; }
		else if (z >= ceiling.z(x, y)) { hit = CEILING; texture = ceilingpic; }
		else if (next == null || z < bf || z > bc || (l.flags & walls) != 0) {
			hit = WALL;
			tier = tier(next, z, bf, bc);
			if (impact) Specials.activate(l, ignore, s, Line.IMPACT);
		} else {
			boolean setF = false, setC = false;
			for (F3DFloor r : next.ffloors) {
				if (r.is(F3DFloor.SHOOTTHROUGH) == inShootThrough || !r.is(F3DFloor.EXISTS)) continue;
				double b = r.bottom.z(x, y), t = r.top.z(x, y), cx = next.centerspot.x(), cy = next.centerspot.y();
				if (z > t) {
					if ((t < bf && !setF || Math.abs(bf - t) < EPSILON) && r.top.z(cx, cy) > nf.z(cx, cy)) bf = t - EPSILON;
					if (bf < t) { setF = true; nf = r.top; nfp = r.topSurface.texture; bf = t; }
				} else if (z < b) {
					if ((b > bc && !setC || Math.abs(bc - b) < EPSILON) && r.bottom.z(cx, cy) < nc.z(cx, cy)) bc = b + EPSILON;
					if (bc > b) { setC = true; nc = r.bottom; ncp = r.bottomSurface.texture; bc = b; }
				} else {
					hit = WALL;
					tier = FFLOOR;
					ffloor = r;
					break;
				}
			}
			if (impact && (hit == NOTHING || l.special != 0)) Specials.activate(l, ignore, s, Line.IMPACT);
		}
		if ((hit == FLOOR || hit == CEILING) && !plane(hit == FLOOR ? floor : ceiling)) {
			hit = NOTHING;
			if (next == null || z <= bf || z >= bc) {
				hit = WALL;
				tier = tier(next, z, bf, bc);
				if (impact) Specials.activate(l, ignore, s, Line.IMPACT);
			}
		}
		if (hit == WALL) {
			pos = p;
			distance = d;
			line = l;
			side = s;
		}
		if (hit != NOTHING || next == null) return false;
		sector = next;
		floor = nf;
		ceiling = nc;
		floorpic = nfp;
		ceilingpic = ncp;
		entered = d;
		return true;
	}

	private static int tier(Sector next, double z, double bf, double bc) { return next == null ? MIDDLE : z <= bf ? LOWER : z >= bc ? UPPER : MIDDLE; }

	/** True when it goes on behind the actor. */
	private boolean thing(Actor a, double d, Vec3 p) {
		boolean above = p.z() > a.top();
		if (above || p.z() < a.pos.z()) {
			if (above ? dir.z() >= 0 : dir.z() <= 0) return true;
			d = ((above ? a.top() : a.pos.z()) - start.z()) / dir.z();
			if (d > max) return true;
			p = start.plus(dir.times(d));
			if (Math.abs(p.x() - a.pos.x()) > a.radius || Math.abs(p.y() - a.pos.y()) > a.radius) return true;
		}
		if (!sector.ffloors.isEmpty()) {
			boolean over = p.z() > ceiling.z(p.x(), p.y());
			if (over || p.z() < floor.z(p.x(), p.y())) {
				hit = plane(over ? ceiling : floor) ? over ? CEILING : FLOOR : NOTHING;
				texture = over ? ceilingpic : floorpic;
				return false;
			}
		}
		probe = p;
		if (skip.test(a)) return true;
		hit = ACTOR;
		pos = p;
		distance = d;
		actor = a;
		return false;
	}
}
