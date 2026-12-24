package pinkvalley.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import pinkvalley.script.Rng;
import pinkvalley.script.ZClass;

/** Floors, ceilings and lifts that move, and what happens to those standing there. Ported from GZDoom's p_map.cpp, dsectoreffect.cpp, a_floor.cpp and a_ceiling.cpp. */
final class Movers {
	private Movers() {}

	static final int EFFECT = 101;
	private static final Rng CRUNCH = Rng.get("DoCrunch");

	enum Result { OK, CRUSHED, PAST }

	// ---- moving a plane ----

	/** Moves a floor or ceiling towards a plane distance and takes the actors along. "crush" is the damage, below 0 the plane stops instead. */
	static Result move(Sector s, int which, double speed, double dest, int crush, int dir, boolean hexen, boolean instant) {
		Plane p = s.plane(which), other = s.plane(1 - which);
		double last = p.d, step = dir * speed;
		// Towards the other plane the way ends where they meet.
		boolean closing = dir > 0 == (which == Sector.FLOOR);
		if (closing && !p.sloped() && !other.sloped() && (which == Sector.FLOOR ? -dest > other.d : dest < -other.d)) dest = -other.d;
		double to = last - step * p.c;
		boolean arrives = dir > 0 == p.c > 0 ? to <= dest : to >= dest;
		if (arrives) {
			double way = (last - dest) / p.c;
			p.d = dest;
			boolean squeezes = which == Sector.CEILING && dir < 0 && crush >= 0 && !hexen && to == dest;
			if (change(s, which, crush, way, instant) && !squeezes) {
				p.d = last;
				change(s, which, crush, -way, instant);
			} else s.surface[which].height += way;
			return Result.PAST;
		}
		p.d = to;
		if (change(s, which, crush, step, instant)) {
			if (closing && crush >= 0 && !hexen) {
				s.surface[which].height += step;
				return Result.CRUSHED;
			}
			p.d = last;
			change(s, which, crush, -step, instant);
			return Result.CRUSHED;
		}
		s.surface[which].height += step;
		return Result.OK;
	}

	/** What a plane is doing to the actors around it. */
	private static final class Push {
		boolean nofit, instant;
		int crush;
		double amount;
		Sector sector;
	}

	/** Fits all actors to a plane that was moved by "way". True when somebody has no room. */
	static boolean change(Sector s, int which, int crush, double way, boolean instant) {
		Push p = new Push();
		p.crush = crush;
		p.amount = Math.abs(way);
		p.sector = s;
		p.instant = instant;
		for (Sector a : s.attached) {
			F3DFloor.recalculate(a);
			// The model's ceiling is the top of the 3D floor.
			each(a, which == Sector.CEILING ? way >= 0 ? t -> floorRaise(t, p) : t -> floorDrop(t, p) : way >= 0 ? t -> ceilingRaise(t) : t -> ceilingLower(t, p));
		}
		F3DFloor.recalculate(s);
		each(s, which == Sector.FLOOR ? way < 0 ? t -> floorDrop(t, p) : t -> floorRaise(t, p) : way < 0 ? t -> ceilingLower(t, p) : t -> ceilingRaise(t));
		return p.nofit;
	}

	private static void each(Sector s, Consumer<Actor> f) {
		Set<Actor> seen = new HashSet<>();
		boolean more = true;
		while (more) {
			more = false;
			for (Actor a : List.copyOf(s.touching).reversed()) {
				if (a.bDestroyed || !s.touching.contains(a) || !seen.add(a)) continue;
				more = true;
				if (!a.bNOBLOCKMAP || a.bMOVEWITHSECTOR) f.accept(a);
			}
		}
	}

	private static boolean adjust(Actor a) {
		FCheckPosition tm = new FCheckPosition();
		tm.fromPMove = a.bCANPASS && a.bISMONSTER;
		boolean good = Move.checkPosition(a, a.pos.xy(), tm, false);
		if (a.bACTLIKEBRIDGE) Move.findFloorCeiling(a, Move.ONLY_SPAWN_POS);
		else {
			a.floorZ = tm.floorz;
			a.ceilingZ = tm.ceilingz;
			a.dropoffZ = tm.dropoffz;
			a.floorpic = tm.floorpic;
			a.floorsector = tm.floorsector;
			a.ceilingpic = tm.ceilingpic;
			a.ceilingsector = tm.ceilingsector;
		}
		return good;
	}

	private static void lift(Actor a, double z, boolean instant) {
		if (instant) {
			a.prev = a.prev.plusZ(z - a.pos.z());
			a.teleported = true;
		}
		a.SetZ(z);
	}

	private static void view(Actor a, double oldz) {
		if (a.player != null && a.player.mo == a) a.player.viewz += a.pos.z() - oldz;
	}

	private static void floorDrop(Actor a, Push p) {
		double oldfloor = a.floorZ, oldz = a.pos.z();
		adjust(a);
		if (oldfloor == a.floorZ || a.bACTLIKEBRIDGE) return;
		if (a.vel.z() == 0 && (!a.bNOGRAVITY || oldz == oldfloor && !a.bNOLIFTDROP)) {
			if (a.bNOGRAVITY || a.bMOVEWITHSECTOR || ((p.sector.flags & Sector.FLOOR_DROP) != 0 || p.amount < 9) && oldz - a.floorZ <= p.amount) lift(a, a.floorZ, p.instant);
		} else if (oldz != oldfloor && !a.bNOLIFTDROP && a.bNOGRAVITY && a.bRELATIVETOFLOOR) lift(a, oldz - oldfloor + a.floorZ, p.instant);
		view(a, oldz);
	}

	private static void floorRaise(Actor a, Push p) {
		double oldfloor = a.floorZ, oldz = a.pos.z();
		adjust(a);
		if (oldfloor == a.floorZ) return;
		if (oldz <= a.floorZ) {
			if (a.bACTLIKEBRIDGE) {
				p.nofit = true;
				return;
			}
			lift(a, a.floorZ, p.instant);
		} else if (a.bNOGRAVITY && a.bRELATIVETOFLOOR) lift(a, oldz - oldfloor + a.floorZ, p.instant);
		else return;
		int r = pushUp(a, p);
		if (r != 0) crunch(a, p);
		if (r == 2 && !a.bDestroyed) a.SetZ(oldz);
		view(a, oldz);
	}

	private static void ceilingLower(Actor a, Push p) {
		double oldz = a.pos.z();
		boolean onfloor = oldz <= a.floorZ;
		adjust(a);
		if (a.top() > a.ceilingZ) {
			if (a.bACTLIKEBRIDGE) {
				p.nofit = true;
				return;
			}
			a.SetZ(Math.max(a.ceilingZ - a.height, a.floorZ));
			if (pushDown(a, p) != 0) {
				if (onfloor) a.SetZ(a.floorZ);
				crunch(a, p);
			}
		}
		view(a, oldz);
	}

	private static void ceilingRaise(Actor a) {
		boolean good = adjust(a);
		double oldz = a.pos.z();
		if (a.bACTLIKEBRIDGE) return;
		if (oldz < a.floorZ && !a.bNOLIFTDROP) {
			a.SetZ(a.floorZ);
			if (a.top() > a.ceilingZ) a.SetZ(a.ceilingZ - a.height);
		} else if (a.bCANPASS && !good && a.top() < a.ceilingZ) {
			Actor on = Move.onActor(a, true);
			if (on != null && on.pos.z() <= oldz) a.SetZ(Math.min(a.ceilingZ - a.height, on.top()));
		}
		view(a, oldz);
	}

	/** Those who overlap an actor from above or below. */
	private static List<Actor> stacked(Actor a, boolean above) {
		List<Actor> l = new ArrayList<>();
		if (a.bNOCLIP || !a.bSOLID) return l;
		for (Actor o : a.level.blockmap.things(a.pos.x(), a.pos.y(), a.radius)) {
			double d = a.radius + o.radius;
			if (o == a || o.bDestroyed || Math.abs(o.pos.x() - a.pos.x()) >= d || Math.abs(o.pos.y() - a.pos.y()) >= d || !o.bSOLID || o.bSPECIAL || o.bCORPSE && !a.bICECORPSE) continue;
			if (!o.bCANPASS && !a.bCANPASS && !o.bISMONSTER && !a.bISMONSTER) continue;
			if (above ? o.pos.z() > a.pos.z() && o.pos.z() <= a.top() : o.top() <= a.top() && o.top() > a.pos.z()) l.add(o);
		}
		return l;
	}

	private static boolean ignores(Actor a, Actor o) {
		return a.bTHRUSPECIES && a.GetSpecies().equals(o.GetSpecies()) || a.bMISSILE && o.bREFLECTIVE && o.bTHRUREFLECT || !Move.canCollide(a, o);
	}

	private static boolean fixed(Actor a, Actor o) { return !o.bCANPASS || !o.bISMONSTER && o.mass > a.mass || o.bACTLIKEBRIDGE; }

	/** 0 = fits, 1 = hits the ceiling, 2 = somebody else is in the way. */
	private static int pushUp(Actor a, Push p) {
		if (a.top() > a.ceilingZ) return 1;
		if (a.bTHRUACTORS) return 0;
		for (Actor o : stacked(a, true)) {
			if (ignores(a, o)) continue;
			if (fixed(a, o)) return 2;
			double oldz = o.pos.z();
			adjust(o);
			o.SetZ(a.top() + Move.EPSILON);
			if (pushUp(o, p) != 0) {
				crunch(o, p);
				if (!o.bDestroyed) o.SetZ(oldz);
				return 2;
			}
			if (p.instant) {
				o.prev = o.prev.plusZ(o.pos.z() - oldz);
				o.teleported = true;
			}
		}
		return 0;
	}

	private static int pushDown(Actor a, Push p) {
		if (a.pos.z() <= a.floorZ) return 1;
		for (Actor o : stacked(a, false)) {
			if (ignores(a, o)) continue;
			if (fixed(a, o)) return 2;
			double oldz = o.pos.z();
			adjust(o);
			if (oldz <= a.pos.z() - o.height) continue;
			o.SetZ(a.pos.z() - o.height);
			if (pushDown(o, p) != 0) {
				crunch(o, p);
				if (!o.bDestroyed) o.SetZ(oldz);
				return 2;
			}
		}
		return 0;
	}

	private static void crunch(Actor a, Push p) {
		if (!a.Grind(true)) return;
		p.nofit = true;
		if (p.crush <= 0 || (a.level.maptime & 3) != 0) return;
		int n = Combat.damage(a, null, null, p.crush, "crush", 0, 0);
		if (a.bINVULNERABLE || a.bDORMANT) return;
		if (!a.bNOBLOOD) {
			Combat.traceBleed(n > 0 ? n : p.crush, a, null);
			ZClass c = a.GetBloodType(0);
			if (c != null) {
				Actor b = Actor.Spawn(c, a.pos.plusZ(a.height / 2), 1);
				b.vel = new Vec3(CRUNCH.random2() / 16.0, CRUNCH.random2() / 16.0, b.vel.z());
				if (!b.bDONTTRANSLATE) b.translation = a.bloodTranslation;
				if (b.bPUFFGETSOWNER) b.target = a;
			}
		}
		if (!a.crushPainSound.isEmpty() && !Sounds.playing(a, -1, a.crushPainSound)) Sounds.play(a, a.crushPainSound, Sounds.VOICE, 0, 1, Sounds.NORMAL, 0, 0);
	}

	// ---- heights around a sector ----

	/** A height and the corner where it was found. */
	record Found(double z, Vertex at) {
		/** Plane distance that puts a plane at this height there. */
		double dist(Plane p, double more) { return -(p.a * at.x + p.b * at.y + p.c * (z + more)); }
	}

	static Sector next(Line l, Sector s) {
		if (!l.is(Line.TWO_SIDED) || l.back == null) return null;
		return l.front.sector != s ? l.front.sector : l.back.sector != s ? l.back.sector : null;
	}

	/** Highest or lowest neighbouring plane. "lowest" for floors only counts what is below the sector's own floor. */
	private static Found extreme(Sector s, int which, boolean highest) {
		Vertex v = s.lines.getFirst().v1;
		boolean own = which == Sector.FLOOR && !highest;
		double best = own ? s.floorplane.z(v.x, v.y) : highest ? -Float.MAX_VALUE : Float.MAX_VALUE;
		for (Line l : s.lines) {
			Sector o = next(l, s);
			if (o != null) for (Vertex c : new Vertex[] {l.v1, l.v2}) {
				double z = o.plane(which).z(c.x, c.y);
				if (highest ? z <= best : z >= best || own && z >= s.floorplane.z(c.x, c.y)) continue;
				best = z;
				v = c;
			}
		}
		return new Found(best, v);
	}

	/** The next step up or down among the neighbouring floors. */
	private static Found step(Sector s, boolean up) {
		Vertex v = s.lines.getFirst().v1;
		double height = s.floorplane.z(v.x, v.y), diff = Float.MAX_VALUE;
		for (Line l : s.lines) {
			Sector o = next(l, s);
			if (o != null) for (Vertex c : new Vertex[] {l.v1, l.v2}) {
				double z = o.floorplane.z(c.x, c.y), d = (z - s.floorplane.z(c.x, c.y)) * (up ? 1 : -1);
				if (d <= 0 || d >= diff) continue;
				diff = d;
				height = z;
				v = c;
			}
		}
		return new Found(height, v);
	}

	private static Found lowestOwnCeiling(Sector s) {
		Found f = null;
		for (Line l : s.lines) for (Vertex c : new Vertex[] {l.v1, l.v2}) {
			double z = s.ceilingplane.z(c.x, c.y);
			if (f == null || z < f.z) f = new Found(z, c);
		}
		return f;
	}

	private static double centerDist(Sector s, int which, double z) {
		Plane p = s.plane(which);
		return -(p.a * s.centerspot.x() + p.b * s.centerspot.y() + p.c * z);
	}

	// ---- the machines ----

	private abstract static class Machine extends Thinker {
		final Sector sector;
		double speed;
		int crush = -1, dir;
		boolean sound;

		Machine(Sector s, double speed) {
			sector = s;
			this.speed = speed;
			statnum = EFFECT;
		}

		/** GZDoom's "Floor" and "CeilingNormal" sequences. Any sequence number a map sets has no platform sound in Doom, so it means silence. */
		void hum(int channel) {
			sound = sector.seqtype < 0;
			if (sound) Sounds.play(sector, "plats/pt1_mid", channel, Sounds.LOOP, 1, Sounds.IDLE, 0, 0);
		}

		void done(int channel, boolean thud) {
			if (sound) {
				Sounds.out.stop(sector, channel);
				if (thud) Sounds.play(sector, "plats/pt1_stop", channel, 0, 1, Sounds.IDLE, 0, 0);
			}
			Destroy();
		}
	}

	enum FloorKind { LOWER_BY, LOWER_TO_LOWEST, LOWER_TO_NEAREST, RAISE_BY, RAISE_TO_HIGHEST, RAISE_TO_NEAREST, RAISE_TO_LOWEST_CEILING, LOWER_INSTANT }

	private static final class Floor extends Machine {
		double dest;
		boolean hexen, instant;

		Floor(Sector s, double speed) { super(s, speed); }

		@Override public void Tick() {
			if (move(sector, Sector.FLOOR, speed, dest, crush, dir, hexen, instant) != Result.PAST) return;
			sector.floordata = null;
			done(1, true);
		}
	}

	/** Starts all floors with a tag, or the one behind the line when the tag is 0. */
	static boolean floor(Level level, FloorKind kind, Line line, int tag, double speed, double height, int crush) {
		boolean any = false;
		for (Sector s : tagged(level, tag, line)) {
			if (s.floordata != null || s.lines.isEmpty()) continue;
			any = true;
			Floor f = new Floor(s, kind == FloorKind.LOWER_INSTANT ? height : speed);
			f.crush = crush;
			f.hexen = kind.name().startsWith("RAISE");
			f.dir = f.hexen ? 1 : -1;
			Plane p = s.floorplane;
			f.dest = switch (kind) {
				case LOWER_BY, LOWER_INSTANT -> centerDist(s, Sector.FLOOR, Sector.CenterFloor(s) - height);
				case RAISE_BY -> centerDist(s, Sector.FLOOR, Sector.CenterFloor(s) + height);
				case LOWER_TO_LOWEST -> extreme(s, Sector.FLOOR, false).dist(p, 0);
				case RAISE_TO_HIGHEST -> extreme(s, Sector.FLOOR, true).dist(p, 0);
				case LOWER_TO_NEAREST -> step(s, false).dist(p, 0);
				case RAISE_TO_NEAREST -> step(s, true).dist(p, 0);
				case RAISE_TO_LOWEST_CEILING -> {
					Found own = lowestOwnCeiling(s);
					double d = extreme(s, Sector.CEILING, false).dist(p, 0);
					yield -(p.a * own.at.x + p.b * own.at.y + d) / p.c > own.z ? own.dist(p, 0) : d;
				}
			};
			f.instant = f.dir > 0 && f.dest > p.d || f.dir < 0 && f.dest < p.d || f.speed >= Math.abs(p.d - f.dest);
			s.floordata = f;
			level.add(f);
			if (!f.instant || line != null && (line.activation & (Line.USE | Line.PUSH)) != 0 && line.backSector() == s) f.hum(1);
		}
		return any;
	}

	private static final class Ceiling extends Machine {
		double dest;

		Ceiling(Sector s, double speed) { super(s, speed); }

		@Override public void Tick() {
			if (move(sector, Sector.CEILING, speed, dest, crush, dir, false, false) != Result.PAST) return;
			sector.ceilingdata = null;
			done(2, false);
		}
	}

	static boolean ceiling(Level level, Line line, int tag, double speed, double way, int crush) {
		boolean any = false;
		for (Sector s : tagged(level, tag, line)) {
			if (s.ceilingdata != null || s.lines.isEmpty()) continue;
			any = true;
			Ceiling c = new Ceiling(s, speed);
			c.crush = crush;
			c.dir = way < 0 ? -1 : 1;
			Vertex v = s.lines.getFirst().v1;
			c.dest = new Found(s.ceilingplane.z(v.x, v.y), v).dist(s.ceilingplane, way);
			s.ceilingdata = c;
			level.add(c);
			c.hum(2);
		}
		return any;
	}

	private static final class Elevator extends Machine {
		double floor, ceiling;

		Elevator(Sector s, double speed) { super(s, speed); }

		@Override public void Tick() {
			double old = sector.floorplane.d;
			Result r = move(sector, Sector.FLOOR, speed, floor, -1, dir, false, false);
			if (r != Result.CRUSHED) {
				r = move(sector, Sector.CEILING, speed, ceiling, -1, dir, false, false);
				if (r == Result.CRUSHED) move(sector, Sector.FLOOR, speed, old, -1, -dir, false, false);
			}
			if (r != Result.PAST) return;
			sector.floordata = sector.ceilingdata = null;
			done(1, true);
		}
	}

	static boolean elevatorDown(Level level, Line line, int tag, double speed) {
		boolean any = false;
		for (Sector s : tagged(level, tag, line)) {
			if (s.floordata != null || s.ceilingdata != null || s.lines.isEmpty()) continue;
			any = true;
			Elevator e = new Elevator(s, speed);
			e.dir = -1;
			Found f = step(s, false);
			e.floor = f.dist(s.floorplane, 0);
			e.ceiling = f.dist(s.ceilingplane, s.ceilingplane.z(f.at.x, f.at.y) - s.floorplane.z(f.at.x, f.at.y));
			s.floordata = s.ceilingdata = e;
			level.add(e);
			e.hum(1);
		}
		return any;
	}

	/** Tag 0 on a line means the sector behind it. */
	static List<Sector> tagged(Level level, int tag, Line line) {
		List<Sector> l = new ArrayList<>();
		if (tag == 0 && line != null) {
			if (line.back != null) l.add(line.back.sector);
		} else for (Sector s : level.map.sectors) if (s.hasTag(tag)) l.add(s);
		return l;
	}

	// ---- light and scrolling ----

	/** Fire light, sector type 81. */
	static final class FireFlicker extends Thinker {
		private static final Rng RNG = Rng.get("FireFlicker");
		private final Sector sector;
		private final int max, min;
		private int count = 4;

		FireFlicker(Sector s) {
			sector = s;
			statnum = 38;
			max = s.lightlevel;
			int low = max;
			for (Line l : s.lines) {
				Sector o = next(l, s);
				if (o != null) low = Math.min(low, o.lightlevel);
			}
			min = Math.clamp(low + 16, 0, 255);
		}

		@Override public void Tick() {
			if (--count != 0) return;
			int amount = (RNG.next() & 3) << 4;
			Sector.SetLightLevel(sector, sector.lightlevel - amount < min ? min : max - amount);
			count = 4;
		}
	}

	/** Moves a wall or floor texture, or carries what stands on a floor. */
	static final class Scroller extends Thinker {
		final Side side;
		final Sector sector;
		final boolean carry;
		final int parts;
		double dx, dy;

		Scroller(Side side, int parts, double dx, double dy) { this(side, null, false, parts, dx, dy); }
		Scroller(Sector s, boolean carry, double dx, double dy) { this(null, s, carry, 0, dx, dy); }
		private Scroller(Side side, Sector s, boolean carry, int parts, double dx, double dy) {
			this.side = side;
			sector = s;
			this.carry = carry;
			this.parts = parts;
			this.dx = dx;
			this.dy = dy;
			statnum = 32;
		}

		@Override public void Tick() {
			if (dx == 0 && dy == 0) return;
			if (side != null) {
				for (int i = 0; i < 3; i++) if ((parts & 1 << i) != 0) {
					side.offsetX[i] += dx;
					side.offsetY[i] += dy;
				}
			} else if (carry) {
				sector.scrollX += dx;
				sector.scrollY += dy;
			} else {
				Sector.Surface f = sector.surface[Sector.FLOOR];
				Vec2 v = f.angle == 0 ? new Vec2(dx, dy) : Actor.RotateVector(new Vec2(-dx, -dy), f.angle);
				f.panX += v.x();
				f.panY += v.y();
			}
		}
	}

	static void scrollWalls(Level level, int id, boolean back, double dx, double dy) {
		Set<Side> had = new HashSet<>();
		for (Thinker t : level.all(32)) if (t instanceof Scroller s && s.side != null && s.parts == 7 && s.side.line.hasId(id) && s.side == (back ? s.side.line.back : s.side.line.front)) {
			if (dx == 0 && dy == 0) s.Destroy();
			s.dx = dx;
			s.dy = dy;
			had.add(s.side);
		}
		if (dx != 0 || dy != 0) for (Line l : level.map.lines) if (l.hasId(id)) {
			Side s = back ? l.back : l.front;
			if (s != null && !had.contains(s)) level.add(new Scroller(s, 7, dx, dy));
		}
	}

	static void scrollFloor(Level level, int tag, boolean carry, double dx, double dy) {
		boolean had = false;
		for (Thinker t : level.all(32)) if (t instanceof Scroller s && s.sector != null && s.carry == carry && s.sector.hasTag(tag)) {
			had = true;
			s.dx = dx;
			s.dy = dy;
		}
		if (!had && (dx != 0 || dy != 0)) for (Sector s : level.map.sectors) if (s.hasTag(tag)) level.add(new Scroller(s, carry, dx, dy));
	}
}
