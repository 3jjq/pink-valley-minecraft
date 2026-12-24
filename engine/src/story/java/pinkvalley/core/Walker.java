package pinkvalley.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/** Plays the game with the same keys as a person, for the story checks. It finds its way around walls by itself. */
public final class Walker {
	/** Lets one tic pass with these keys held. */
	public interface Keys { void tic(int forward, int side, int buttons); }

	private static final int CELL = 16, RUN = 1 << 25, USE = 2;
	private final Keys keys;
	public int tics;

	public Walker(Keys keys) { this.keys = keys; }

	private static Actor me() { return Globals.players[0].mo; }
	private static Level level() { return Globals.level; }

	private record Cell(int x, int y) {}
	private record Node(Cell cell, double z, double cost, double guess, Node from) {}
	private interface Goal { boolean reached(double x, double y); }

	public void tic(int forward, int buttons) {
		keys.tic(forward, 0, buttons);
		tics++;
	}
	public void rest(int n) { for (int i = 0; i < n && level().leaveTo == null; i++) tic(0, 0); }

	/** Waits until something happened. */
	public void until(String what, int limit, java.util.function.BooleanSupplier ready) {
		for (int i = 0; i < limit; i++) {
			if (ready.getAsBoolean()) return;
			tic(0, 0);
		}
		throw new AssertionError("waited in vain for: " + what + " at " + me().pos);
	}

	/** The way as a list of points, or null. */
	private static List<Vec2> way(double tx, double ty, Goal goal) {
		List<Vec2> w = way(tx, ty, goal, CELL);
		// Narrow places need smaller steps.
		return w != null ? w : way(tx, ty, goal, 4);
	}

	private static List<Vec2> way(double tx, double ty, Goal goal, int cell) {
		Actor a = me();
		Vec3 real = a.pos;
		boolean pickup = a.bPICKUP;
		a.bPICKUP = false;
		// Planning must not set anything off.
		List<Actor> bells = level().actors().stream().filter(o -> o.bBUMPSPECIAL).toList();
		Map<Cell, Double> best = new HashMap<>();
		PriorityQueue<Node> open = new PriorityQueue<>(Comparator.comparingDouble(Node::guess));
		open.add(new Node(new Cell(0, 0), real.z(), 0, 0, null));
		try {
			for (Node n; (n = open.poll()) != null;) {
				if (best.containsKey(n.cell) && best.get(n.cell) <= n.cost) continue;
				best.put(n.cell, n.cost);
				double x = real.x() + n.cell.x * cell, y = real.y() + n.cell.y * cell;
				if (goal.reached(x, y)) {
					List<Vec2> way = new ArrayList<>();
					for (Node m = n; m != null; m = m.from) way.add(new Vec2(real.x() + m.cell.x * cell, real.y() + m.cell.y * cell));
					Collections.reverse(way);
					return way;
				}
				for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) {
					Cell c = new Cell(n.cell.x + dx, n.cell.y + dy);
					if (best.containsKey(c)) continue;
					double nx = x + dx * cell, ny = y + dy * cell;
					if (bells.stream().anyMatch(o -> Math.max(Math.abs(o.pos.x() - nx), Math.abs(o.pos.y() - ny)) < o.radius + a.radius)) continue;
					a.pos = new Vec3(x, y, n.z);
					FCheckPosition tm = new FCheckPosition();
					if (!Move.checkPosition(a, new Vec2(nx, ny), tm, false) || tm.floorz > n.z + 24 || tm.ceilingz - Math.max(tm.floorz, n.z) < a.height) continue;
					double cost = n.cost + Math.hypot(dx, dy) * cell;
					open.add(new Node(c, tm.floorz, cost, cost + Math.hypot(tx - nx, ty - ny), n));
				}
			}
			return null;
		} finally {
			a.pos = real;
			a.bPICKUP = pickup;
			Move.takeSpecials();
		}
	}

	private static void face(double x, double y) { me().angle = Math.toDegrees(Math.atan2(y - me().pos.y(), x - me().pos.x())); }

	/** True when something moved the player somewhere else, or the level is over. */
	private boolean go(String what, double tx, double ty, Goal goal) {
		for (int attempt = 0; attempt < 5; attempt++) {
			List<Vec2> way = way(tx, ty, goal);
			if (way == null) throw new AssertionError("no way to " + what + " from " + me().pos + " in " + level().mapname);
			int at = 0, still = 0;
			while (at < way.size()) {
				Vec3 before = me().pos;
				Vec2 to = way.get(at);
				if (Math.hypot(to.x() - before.x(), to.y() - before.y()) < (at == way.size() - 1 ? 3 : Math.min(14, Math.max(4, Math.hypot(to.x() - way.get(at + 1).x(), to.y() - way.get(at + 1).y()) * 0.8)))) { at++; continue; }
				face(to.x(), to.y());
				tic(0x3200, RUN);
				if (level().leaveTo != null) return true;
				double d = Math.hypot(me().pos.x() - before.x(), me().pos.y() - before.y());
				if (d > 100) return true;
				still = d < 0.05 ? still + 1 : 0;
				if (still > 20) break;
			}
			if (at == way.size()) return false;
		}
		throw new AssertionError("stuck on the way to " + what + " at " + me().pos);
	}

	/** Walks there; throws when there is no way. */
	public void to(double x, double y) { go(x + " " + y, x, y, (a, b) -> Math.hypot(a - x, b - y) < CELL); }

	/** Whether the player could walk there now. */
	public boolean reaches(double x, double y) { return way(x, y, (a, b) -> Math.hypot(a - x, b - y) < CELL) != null; }

	private static double side(Line l, double x, double y) { return ((x - l.v1.x) * l.dy - (y - l.v1.y) * l.dx) / Math.hypot(l.dx, l.dy); }

	/** Whether the player could walk up to a line now. */
	public boolean reaches(int line) {
		Line l = level().map.lines[line];
		double x = (l.v1.x + l.v2.x) / 2, y = (l.v1.y + l.v2.y) / 2;
		return way(x, y, (a, b) -> side(l, a, b) > 0 && Math.hypot(a - x, b - y) < 38) != null;
	}

	/** Walks up to a line, looks at it and presses "use". */
	public void use(int line) {
		Line l = level().map.lines[line];
		double x = (l.v1.x + l.v2.x) / 2, y = (l.v1.y + l.v2.y) / 2;
		go("line " + line, x, y, (a, b) -> side(l, a, b) > 0 && Math.hypot(a - x, b - y) < 38);
		face(x, y);
		rest(3);
		face(x, y);
		tic(0, USE);
		tic(0, 0);
	}

	/** Walks over a line, in either direction. */
	public void cross(int line) {
		Line l = level().map.lines[line];
		double x = (l.v1.x + l.v2.x) / 2, y = (l.v1.y + l.v2.y) / 2, before = side(l, me().pos.x(), me().pos.y()) > 0 ? 1 : -1, len = Math.hypot(l.dx, l.dy);
		if (go("line " + line, x, y, (a, b) -> Math.abs(side(l, a, b)) < 24 && Math.hypot(a - x, b - y) < Math.max(len / 2, 20))) return;
		// Straight on and towards its middle by turns; there may be a wall right behind it or beside it.
		for (int i = 0; i < 200; i++) {
			Vec3 p = me().pos;
			if (side(l, p.x(), p.y()) * before <= 0) return;
			if (i % 60 < 30) me().angle = Math.toDegrees(Math.atan2(l.dx * before, -l.dy * before));
			else face(x - l.dy / len * before * 24, y + l.dx / len * before * 24);
			tic(0x3200, RUN);
			if (level().leaveTo != null || Math.hypot(me().pos.x() - p.x(), me().pos.y() - p.y()) > 100) return;
		}
		throw new AssertionError("could not cross line " + line + " at " + me().pos);
	}

	/** Walks into a thing. */
	public void touch(Actor t) {
		if (go(t.zclass.displayName, t.pos.x(), t.pos.y(), (a, b) -> Math.max(Math.abs(a - t.pos.x()), Math.abs(b - t.pos.y())) < me().radius + t.radius + 12)) return;
		for (int i = 0; i < 35; i++) {
			Vec3 p = me().pos;
			face(t.pos.x(), t.pos.y());
			tic(0x3200, RUN);
			if (level().leaveTo != null || t.bDestroyed || t.owner != null || Math.hypot(me().pos.x() - p.x(), me().pos.y() - p.y()) > 100) return;
		}
	}

	/** Walks up to a thing and holds "fire" until something happened. */
	public void hit(Actor t, double near, String what, int limit, java.util.function.BooleanSupplier done) {
		if (Math.hypot(me().pos.x() - t.pos.x(), me().pos.y() - t.pos.y()) > near) go(t.zclass.displayName, t.pos.x(), t.pos.y(), (a, b) -> Math.hypot(a - t.pos.x(), b - t.pos.y()) < near);
		for (int i = 0; i < limit; i++) {
			face(t.pos.x(), t.pos.y());
			tic(0, 1);
			if (done.getAsBoolean()) return;
		}
		throw new AssertionError("hitting " + t.zclass.displayName + " did not lead to: " + what + " at " + me().pos);
	}
}
