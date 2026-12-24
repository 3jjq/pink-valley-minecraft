package pinkvalley.core;

import java.util.ArrayList;
import java.util.List;

/** Grid of 128 unit squares for finding lines and actors near a place. */
final class Blockmap {
	static final int SIZE = 128;
	final double x0, y0;
	final int width, height;
	private final Line[][] lines;
	private final ArrayList<Actor>[] things;

	@SuppressWarnings("unchecked")
	Blockmap(LevelMap m) {
		double l = Double.MAX_VALUE, b = l, r = -l, t = -l;
		for (Vertex v : m.vertices) {
			l = Math.min(l, v.x);
			r = Math.max(r, v.x);
			b = Math.min(b, v.y);
			t = Math.max(t, v.y);
		}
		x0 = Math.floor(l);
		y0 = Math.floor(b);
		width = (int) ((r - x0) / SIZE) + 1;
		height = (int) ((t - y0) / SIZE) + 1;
		List<Line>[] at = new List[width * height];
		for (Line n : m.lines) {
			for (int y = row(n.bottom()); y <= row(n.top()); y++) for (int x = column(n.left()); x <= column(n.right()); x++) {
				// A little larger than the square, so lines on its edge belong to both sides.
				if (n.dx != 0 && n.dy != 0 && n.sideOfBox(x0 + (x + 0.5) * SIZE, y0 + (y + 0.5) * SIZE, SIZE / 2.0 + 0.01) != -1) continue;
				int i = y * width + x;
				if (at[i] == null) at[i] = new ArrayList<>();
				at[i].add(n);
			}
		}
		lines = new Line[at.length][];
		for (int i = 0; i < at.length; i++) lines[i] = at[i] == null ? new Line[0] : at[i].toArray(Line[]::new);
		things = new ArrayList[at.length];
	}

	/** Lines that move and are looked up by where they are now. */
	private final List<Line> loose = new ArrayList<>();

	void loosen(List<Line> l) {
		loose.addAll(l);
		for (int i = 0; i < lines.length; i++) lines[i] = java.util.Arrays.stream(lines[i]).filter(n -> !l.contains(n)).toArray(Line[]::new);
	}

	int column(double x) { return (int) Math.floor((x - x0) / SIZE); }
	int row(double y) { return (int) Math.floor((y - y0) / SIZE); }

	/** Lines in the squares a box touches, each once. */
	List<Line> lines(double x, double y, double r) {
		int stamp = ++Globals.validcount;
		List<Line> out = new ArrayList<>();
		int x1 = Math.max(0, column(x - r)), x2 = Math.min(width - 1, column(x + r)), y2 = Math.min(height - 1, row(y + r));
		for (int by = Math.max(0, row(y - r)); by <= y2; by++) for (int bx = x1; bx <= x2; bx++) addLines(bx, by, stamp, out);
		return out;
	}

	void addLines(int bx, int by, int stamp, List<Line> out) {
		if (bx < 0 || by < 0 || bx >= width || by >= height) return;
		for (Line n : lines[by * width + bx]) if (n.validcount != stamp) {
			n.validcount = stamp;
			out.add(n);
		}
		for (Line n : loose) if (n.validcount != stamp && column(n.left()) <= bx && column(n.right()) >= bx && row(n.bottom()) <= by && row(n.top()) >= by) {
			n.validcount = stamp;
			out.add(n);
		}
	}

	/** Actors linked into the squares a box touches, each once. A copy, so they may move or vanish meanwhile. */
	List<Actor> things(double x, double y, double r) {
		int stamp = ++Globals.validcount;
		List<Actor> out = new ArrayList<>();
		int x1 = Math.max(0, column(x - r)), x2 = Math.min(width - 1, column(x + r)), y2 = Math.min(height - 1, row(y + r));
		for (int by = Math.max(0, row(y - r)); by <= y2; by++) for (int bx = x1; bx <= x2; bx++) addThings(bx, by, stamp, out);
		return out;
	}

	/** The one linked last comes first, as in GZDoom. */
	void addThings(int bx, int by, int stamp, List<Actor> out) {
		if (bx < 0 || by < 0 || bx >= width || by >= height) return;
		ArrayList<Actor> l = things[by * width + bx];
		if (l == null) return;
		for (int i = l.size() - 1; i >= 0; i--) {
			Actor a = l.get(i);
			if (a.validcount == stamp) continue;
			a.validcount = stamp;
			out.add(a);
		}
	}

	/** First actor that passes, square by square in growing rings around another one. */
	Actor search(Actor a, int distance, java.util.function.Predicate<Actor> ok) {
		int sx = column(a.pos.x()), sy = row(a.pos.y());
		Actor r = first(sx, sy, ok);
		for (int n = 1; r == null && n <= distance; n++) {
			int x1 = Math.clamp(sx - n, 0, width - 1), y1 = Math.clamp(sy - n, 0, height - 1), x2 = Math.min(sx + n, width - 1), y2 = Math.min(sy + n, height - 1);
			if (x2 < 0 || y2 < 0) continue;
			for (int x = x1; r == null && x <= x2; x++) r = first(x, y1, ok);
			for (int y = y1; r == null && y <= y2; y++) r = first(x2, y, ok);
			for (int x = x2; r == null && x >= x1; x--) r = first(x, y2, ok);
			for (int y = y2; r == null && y > y1; y--) r = first(x1, y, ok);
		}
		return r;
	}

	private Actor first(int x, int y, java.util.function.Predicate<Actor> ok) {
		if (x < 0 || y < 0 || x >= width || y >= height || things[y * width + x] == null) return null;
		for (Actor a : things[y * width + x].reversed().toArray(Actor[]::new)) if (!a.bDestroyed && ok.test(a)) return a;
		return null;
	}

	void link(Actor a) {
		int x1 = Math.max(0, column(a.pos.x() - a.radius)), x2 = Math.min(width - 1, column(a.pos.x() + a.radius));
		int y1 = Math.max(0, row(a.pos.y() - a.radius)), y2 = Math.min(height - 1, row(a.pos.y() + a.radius));
		if (x1 > x2 || y1 > y2) return;
		a.blocks = new int[(x2 - x1 + 1) * (y2 - y1 + 1)];
		int n = 0;
		for (int y = y1; y <= y2; y++) for (int x = x1; x <= x2; x++) {
			int i = y * width + x;
			if (things[i] == null) things[i] = new ArrayList<>();
			things[i].add(a);
			a.blocks[n++] = i;
		}
	}

	void unlink(Actor a) {
		if (a.blocks == null) return;
		for (int i : a.blocks) things[i].remove(a);
		a.blocks = null;
	}
}
