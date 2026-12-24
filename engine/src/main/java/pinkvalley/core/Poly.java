package pinkvalley.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** A piece of wall that slides around, like the doors of the supermarket. Ported from GZDoom's po_man.cpp. */
public final class Poly {
	private static final int ANCHOR = 9300, START_LINE = 1;

	public final int tag;
	private final Level level;
	private final List<Side> sides = new ArrayList<>();
	public final List<Line> lines = new ArrayList<>();
	private final Set<Vertex> vertices = new LinkedHashSet<>();
	private Door door;
	private boolean blocked;

	private Poly(Level level, int tag) {
		this.level = level;
		this.tag = tag;
	}

	/** Collects the doors of a map and puts them from where they were drawn to where they belong. */
	static List<Poly> load(Level level) {
		List<Poly> all = new ArrayList<>();
		for (MapThing t : level.map.things) {
			if (t.type != ANCHOR + 1) continue;
			Poly p = new Poly(level, (int) t.angle);
			for (Line l : level.map.lines) if (l.special == START_LINE && l.args[0] == p.tag && p.sides.isEmpty()) p.collect(l.front);
			MapThing anchor = null;
			for (MapThing a : level.map.things) if (a.type == ANCHOR && (int) a.angle == p.tag) anchor = a;
			if (p.sides.isEmpty() || anchor == null) {
				level.problems.add("sliding wall " + p.tag + " is incomplete");
				continue;
			}
			p.shift(new Vec2(t.x - anchor.x, t.y - anchor.y));
			level.blockmap.loosen(p.lines);
			all.add(p);
		}
		for (Line l : level.map.lines) if (l.special == START_LINE) l.special = 0;
		return all;
	}

	private void collect(Side first) {
		List<Vertex> todo = new ArrayList<>(List.of(start(first)));
		for (int i = 0; i < todo.size(); i++) for (Side s : level.map.sides) if (s.line != null && start(s) == todo.get(i) && !sides.contains(s)) {
			sides.add(s);
			if (!lines.contains(s.line)) lines.add(s.line);
			vertices.add(s.line.v1);
			vertices.add(s.line.v2);
			if (!todo.contains(end(s))) todo.add(end(s));
		}
	}

	private static Vertex start(Side s) { return s.line.front == s ? s.line.v1 : s.line.v2; }
	private static Vertex end(Side s) { return s.line.front == s ? s.line.v2 : s.line.v1; }

	private void shift(Vec2 by) {
		for (Vertex v : vertices) {
			v.x += by.x();
			v.y += by.y();
		}
	}

	private boolean move(Vec2 by) {
		double[] old = box();
		shift(by);
		boolean stopped = false;
		for (Side s : sides) stopped |= hits(s);
		if (stopped) {
			shift(by.times(-1));
			return false;
		}
		double[] now = box();
		double l = Math.min(old[0], now[0]), b = Math.min(old[1], now[1]), r = Math.max(old[2], now[2]), t = Math.max(old[3], now[3]);
		for (Actor a : level.blockmap.things((l + r) / 2, (b + t) / 2, Math.max(r - l, t - b) / 2)) {
			if (a.pos.x() + a.radius > l && a.pos.x() - a.radius < r && a.pos.y() + a.radius > b && a.pos.y() - a.radius < t) Move.findFloorCeiling(a, 0);
		}
		return true;
	}

	private double[] box() {
		double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
		for (Vertex v : vertices) {
			b[0] = Math.min(b[0], v.x);
			b[1] = Math.min(b[1], v.y);
			b[2] = Math.max(b[2], v.x);
			b[3] = Math.max(b[3], v.y);
		}
		return b;
	}

	/** Pushes away whoever stands in the way of a side. */
	private boolean hits(Side s) {
		Line l = s.line;
		boolean any = false;
		for (Actor a : level.blockmap.things((l.v1.x + l.v2.x) / 2, (l.v1.y + l.v2.y) / 2, Math.max(Math.abs(l.dx), Math.abs(l.dy)) / 2)) {
			if (!a.bSOLID || a.bNOCLIP || !l.cuts(a.pos.x(), a.pos.y(), a.radius)) continue;
			boolean hard = l.back == null || Move.blocks(l, a);
			if (l.back != null) {
				boolean front = l.sideOf(a.pos.x(), a.pos.y()) == 0;
				if ((front ? l.front : l.back) != s) continue;
				Sector o = (front ? l.back : l.front).sector;
				hard |= a.pos.z() < o.floorplane.z(a.pos.x(), a.pos.y()) || a.top() > o.ceilingplane.z(a.pos.x(), a.pos.y());
			}
			if (!hard) continue;
			any = true;
			if (!a.bSHOOTABLE && a.player == null) continue;
			double angle = l.angle() + (l.front == s ? 0 : 180) - 90;
			a.vel = a.vel.withXy(a.vel.xy().plus(Vec2.polar(angle, door == null ? 1 : Math.clamp(door.speed / 8, 1, 4))));
		}
		return any;
	}

	/** Opens the door sideways; it closes again after "delay" tics, or never when that is negative. */
	boolean slide(double speed, double angle, int delay, double distance) {
		if (door != null || blocked) return false;
		door = new Door(speed, angle, delay, distance);
		level.add(door);
		return true;
	}

	/** The mod's doors make no sound: Doom has no sequence for the number they use. */
	private final class Door extends Thinker {
		final double speed, total;
		final int delay;
		Vec2 way;
		double left;
		int wait;
		boolean closing;

		Door(double speed, double angle, int delay, double distance) {
			this.speed = speed;
			this.delay = delay;
			way = Vec2.polar(angle, speed);
			left = total = distance;
		}

		@Override public void Tick() {
			if (wait > 0) {
				wait--;
				return;
			}
			if (left <= 0 || move(way)) {
				left -= Math.abs(speed);
				if (left > 0) return;
				if (!closing && delay >= 0) {
					left = total;
					closing = true;
					wait = delay;
					way = way.times(-1);
				} else {
					if (!closing) blocked = true;
					door = null;
					Destroy();
				}
			} else if (closing) {
				left = total - left;
				way = way.times(-1);
				closing = false;
			}
		}
	}
}
