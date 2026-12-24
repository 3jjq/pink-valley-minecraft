package pinkvalley.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;


/**
 * Cuts the map into convex leaves. Each leaf keeps its full outline, so floors can be drawn as polygon fans and
 * "which sector is this point in" is one walk down the tree.
 */
public final class Bsp {
	private static final double EPS = 1.0 / 256;

	public static final class Leaf {
		/** Outline, clockwise or counter-clockwise depending on the map; x0,y0,x1,y1... */
		public double[] outline;
		public Sector sector;
		/** Closest room of a leaf outside the map, found when needed. */
		Sector nearest;
	}

	private static final class Seg {
		final Line line;
		final boolean front;
		final double x1, y1, x2, y2;
		boolean used;

		Seg(Line line, boolean front, double x1, double y1, double x2, double y2) {
			this.line = line;
			this.front = front;
			this.x1 = x1;
			this.y1 = y1;
			this.x2 = x2;
			this.y2 = y2;
		}

		Sector sector() { return (front ? line.front : line.back).sector; }
		double length() { return Math.hypot(x2 - x1, y2 - y1); }
	}

	/** x, y, dx, dy per node. */
	private double[] parts = new double[4096];
	/** right child, left child per node; negative means leaf ~n. */
	private int[] children = new int[2048];
	private int nodes;
	public final List<Leaf> leaves = new ArrayList<>();
	private int root;

	public static Bsp build(LevelMap map) {
		Bsp b = new Bsp();
		List<Seg> segs = new ArrayList<>();
		double minX = 1e9, minY = 1e9, maxX = -1e9, maxY = -1e9;
		for (Line l : map.lines) {
			if (l.front != null) segs.add(new Seg(l, true, l.v1.x, l.v1.y, l.v2.x, l.v2.y));
			if (l.back != null) segs.add(new Seg(l, false, l.v2.x, l.v2.y, l.v1.x, l.v1.y));
			minX = Math.min(minX, Math.min(l.v1.x, l.v2.x));
			maxX = Math.max(maxX, Math.max(l.v1.x, l.v2.x));
			minY = Math.min(minY, Math.min(l.v1.y, l.v2.y));
			maxY = Math.max(maxY, Math.max(l.v1.y, l.v2.y));
		}
		minX -= 64; minY -= 64; maxX += 64; maxY += 64;
		List<Leaf> open = new ArrayList<>();
		b.root = b.split(segs, new double[] {minX, minY, maxX, minY, maxX, maxY, minX, maxY}, open);
		// Leaves in the middle of a room touch no line; find their sector by looking for the first wall in sight.
		open.parallelStream().forEach(l -> l.sector = probe(map, l.outline));
		return b;
	}

	private int split(List<Seg> segs, double[] region, List<Leaf> open) {
		Seg p = choose(segs);
		if (p == null) return leaf(segs, region, open);
		double px = p.x1, py = p.y1, len = p.length(), dx = (p.x2 - p.x1) / len, dy = (p.y2 - p.y1) / len;
		// Use the whole line, not the cut piece, so that rounding errors don't add up.
		double full = Math.hypot(p.line.dx, p.line.dy), s = p.front ? 1 : -1;
		dx = s * p.line.dx / full;
		dy = s * p.line.dy / full;
		px = p.line.v1.x;
		py = p.line.v1.y;
		List<Seg> right = new ArrayList<>(), left = new ArrayList<>();
		for (Seg g : segs) {
			double a = (g.x1 - px) * dy - (g.y1 - py) * dx, b = (g.x2 - px) * dy - (g.y2 - py) * dx;
			if (Math.abs(a) < EPS && Math.abs(b) < EPS) {
				g.used = true;
				((g.x2 - g.x1) * dx + (g.y2 - g.y1) * dy > 0 ? right : left).add(g);
			} else if (a > -EPS && b > -EPS) right.add(g);
			else if (a < EPS && b < EPS) left.add(g);
			else {
				double t = a / (a - b), mx = g.x1 + t * (g.x2 - g.x1), my = g.y1 + t * (g.y2 - g.y1);
				Seg g1 = new Seg(g.line, g.front, g.x1, g.y1, mx, my), g2 = new Seg(g.line, g.front, mx, my, g.x2, g.y2);
				g1.used = g2.used = g.used;
				(a > 0 ? right : left).add(g1);
				(a > 0 ? left : right).add(g2);
			}
		}
		int n = nodes++;
		if (parts.length < 4 * nodes) {
			parts = Arrays.copyOf(parts, parts.length * 2);
			children = Arrays.copyOf(children, children.length * 2);
		}
		parts[4 * n] = px;
		parts[4 * n + 1] = py;
		parts[4 * n + 2] = dx;
		parts[4 * n + 3] = dy;
		int r = split(right, clip(region, px, py, dx, dy, 1), open);
		int l = split(left, clip(region, px, py, dx, dy, -1), open);
		children[2 * n] = r;
		children[2 * n + 1] = l;
		return n;
	}

	private static Seg choose(List<Seg> segs) {
		List<Seg> c = new ArrayList<>();
		for (Seg s : segs) if (!s.used) c.add(s);
		if (c.isEmpty()) return null;
		int tries = Math.min(c.size(), 24);
		Seg best = null;
		double bestCost = Double.MAX_VALUE;
		// Large sets only need a rough balance, so a sample of them is enough.
		int step = Math.max(1, segs.size() / 400);
		for (int k = 0; k < tries; k++) {
			Seg p = c.get((int) ((long) k * c.size() / tries));
			double len = p.length(), dx = (p.x2 - p.x1) / len, dy = (p.y2 - p.y1) / len;
			int r = 0, l = 0, cut = 0;
			for (int i = 0; i < segs.size(); i += step) {
				Seg g = segs.get(i);
				double a = (g.x1 - p.x1) * dy - (g.y1 - p.y1) * dx, b = (g.x2 - p.x1) * dy - (g.y2 - p.y1) * dx;
				if (a > -EPS && b > -EPS) r++;
				else if (a < EPS && b < EPS) l++;
				else cut++;
			}
			double cost = Math.abs(r - l) + 8.0 * cut + (dx == 0 || dy == 0 ? 0 : 4);
			if (cost < bestCost) {
				bestCost = cost;
				best = p;
			}
		}
		return best;
	}

	/** Keeps the part of a convex polygon on one side; side 1 = right of the partition. */
	private static double[] clip(double[] poly, double px, double py, double dx, double dy, int side) {
		int n = poly.length / 2, out = 0;
		double[] r = new double[poly.length + 4];
		for (int i = 0; i < n; i++) {
			int j = (i + 1) % n;
			double x1 = poly[2 * i], y1 = poly[2 * i + 1], x2 = poly[2 * j], y2 = poly[2 * j + 1];
			double a = side * ((x1 - px) * dy - (y1 - py) * dx), b = side * ((x2 - px) * dy - (y2 - py) * dx);
			if (a >= -1e-7) {
				r[out++] = x1;
				r[out++] = y1;
			}
			if (a > 1e-7 && b < -1e-7 || a < -1e-7 && b > 1e-7) {
				double t = a / (a - b);
				if (out + 2 > r.length) r = Arrays.copyOf(r, r.length + 4);
				r[out++] = x1 + t * (x2 - x1);
				r[out++] = y1 + t * (y2 - y1);
			}
		}
		return Arrays.copyOf(r, out);
	}

	private int leaf(List<Seg> segs, double[] region, List<Leaf> open) {
		Leaf l = new Leaf();
		l.outline = region;
		double best = 0;
		for (Seg s : segs) if (s.length() > best) {
			best = s.length();
			l.sector = s.sector();
		}
		if (segs.isEmpty() && region.length >= 6) open.add(l);
		leaves.add(l);
		return ~(leaves.size() - 1);
	}

	private static Sector probe(LevelMap map, double[] o) {
		double cx = 0, cy = 0;
		for (int i = 0; i < o.length; i += 2) {
			cx += o[i];
			cy += o[i + 1];
		}
		cx /= o.length / 2.0;
		cy /= o.length / 2.0;
		Line near = null;
		double best = Double.MAX_VALUE;
		for (Line l : map.lines) {
			double mx = (l.v1.x + l.v2.x) / 2 - cx, my = (l.v1.y + l.v2.y) / 2 - cy, d = mx * mx + my * my;
			if (d < best) {
				best = d;
				near = l;
			}
		}
		// Aim slightly off the middle, which avoids passing exactly through corners of symmetric rooms.
		double tx = near.v1.x + 0.4871 * near.dx, ty = near.v1.y + 0.4871 * near.dy, rx = tx - cx, ry = ty - cy;
		double first = 1 + 1e-9;
		Line hit = near;
		for (Line l : map.lines) {
			double den = rx * l.dy - ry * l.dx;
			if (den == 0) continue;
			double qx = l.v1.x - cx, qy = l.v1.y - cy, t = (qx * l.dy - qy * l.dx) / den, u = (qx * ry - qy * rx) / den;
			if (t > 0 && t < first && u >= 0 && u <= 1) {
				first = t;
				hit = l;
			}
		}
		return hit.sideOf(cx, cy) == 0 ? hit.frontSector() : hit.backSector();
	}

	public Leaf leafAt(double x, double y) {
		int n = root;
		while (n >= 0) {
			double a = (x - parts[4 * n]) * parts[4 * n + 3] - (y - parts[4 * n + 1]) * parts[4 * n + 2];
			n = children[2 * n + (a >= 0 ? 0 : 1)];
		}
		return leaves.get(~n);
	}

	public int nodeCount() { return nodes; }
}
