package pinkvalley.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** What a straight path across the map runs into, nearest first. */
final class Traverse {
	private Traverse() {}

	/** "frac" is the part of the way to the crossing. Either a line or an actor. */
	record Cross(double frac, Line line, Actor thing) {}

	static List<Cross> lines(Level level, double x, double y, double dx, double dy) { return path(level, x, y, dx, dy, 0, false); }

	/** "start" is the part of the way to leave out. */
	static List<Cross> path(Level level, double x, double y, double dx, double dy, double start, boolean things) {
		List<Cross> out = new ArrayList<>();
		List<Actor> actors = things ? new ArrayList<>() : null;
		for (Line l : near(level.blockmap, x, y, dx, dy, actors)) {
			if (side(l.v1.x, l.v1.y, x, y, dx, dy) == side(l.v2.x, l.v2.y, x, y, dx, dy)) continue;
			double f = Move.intercept(x, y, dx, dy, l.v1.x, l.v1.y, l.dx, l.dy);
			if (f >= start && f <= 1) out.add(new Cross(f, l, null));
		}
		// An actor is hit where the path crosses one of the two diagonals of its box.
		if (things) for (Actor a : actors) {
			double r = a.radius, x1 = a.pos.x() - r, y1 = a.pos.y() + (dx * dy > 0 ? r : -r), ddy = dx * dy > 0 ? -2 * r : 2 * r;
			if (side(x1, y1, x, y, dx, dy) == side(x1 + 2 * r, y1 + ddy, x, y, dx, dy)) continue;
			double f = Move.intercept(x, y, dx, dy, x1, y1, 2 * r, ddy);
			if (f >= start && f <= 1) out.add(new Cross(f, null, a));
		}
		out.sort(Comparator.comparingDouble(Cross::frac));
		return out;
	}

	private static boolean side(double px, double py, double x, double y, double dx, double dy) { return (py - y) * dx + (x - px) * dy > 0; }

	/** Lines in all squares the path goes through, taken column by column. */
	private static List<Line> near(Blockmap b, double x, double y, double dx, double dy, List<Actor> actors) {
		List<Line> out = new ArrayList<>();
		int stamp = ++Globals.validcount, c1 = b.column(Math.min(x, x + dx)), c2 = b.column(Math.max(x, x + dx));
		for (int c = Math.max(0, c1); c <= Math.min(b.width - 1, c2); c++) {
			double y1 = y, y2 = y + dy;
			if (dx != 0) {
				double l = b.x0 + c * Blockmap.SIZE, f1 = Math.clamp((l - x) / dx, 0, 1), f2 = Math.clamp((l + Blockmap.SIZE - x) / dx, 0, 1);
				y1 = y + dy * f1;
				y2 = y + dy * f2;
			}
			for (int r = b.row(Math.min(y1, y2) - 0.01); r <= b.row(Math.max(y1, y2) + 0.01); r++) {
				b.addLines(c, r, stamp, out);
				if (actors != null) b.addThings(c, r, stamp, actors);
			}
		}
		return out;
	}
}
