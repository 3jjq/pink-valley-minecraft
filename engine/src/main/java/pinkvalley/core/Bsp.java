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
	/** The first line of the map on the same endless line; it decides which way a cut runs (GroupSegPlanes). */
	private Line[] first;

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
		b.first = new Line[map.lines.length];
		java.util.Map<List<Long>, Line> found = new java.util.HashMap<>();
		for (Line l : map.lines) {
			double len = Math.hypot(l.dx, l.dy), s = l.dx < 0 || l.dx == 0 && l.dy < 0 ? -1 : 1, ux = s * l.dx / len, uy = s * l.dy / len;
			b.first[l.index] = found.computeIfAbsent(List.of(Math.round(ux * 65536), Math.round(uy * 65536), Math.round((l.v1.x * uy - l.v1.y * ux) * 64)), k -> l);
		}
		minX -= 64; minY -= 64; maxX += 64; maxY += 64;
		List<Leaf> open = new ArrayList<>();
		b.root = b.split(segs, new double[] {minX, minY, maxX, minY, maxX, maxY, minX, maxY}, open);
		// Leaves in the middle of a room touch no line; find their sector by looking for the first wall in sight.
		open.parallelStream().forEach(l -> l.sector = probe(map, l.outline));
		return b;
	}

	/** The nodes that came with the map, as GZDoom uses them (LoadZNodes). Null when the map has none it could use. */
	public static Bsp read(byte[] d, LevelMap map) {
		if (d == null || d.length < 4) return null;
		int type = switch (new String(d, 0, 4, java.nio.charset.StandardCharsets.ISO_8859_1)) {
			case "XGLN" -> 1;
			case "XGL2" -> 2;
			case "XGL3" -> 3;
			default -> 0;
		};
		if (type == 0) return null;
		var b = java.nio.ByteBuffer.wrap(d, 4, d.length - 4).order(java.nio.ByteOrder.LITTLE_ENDIAN);
		int old = b.getInt(), fresh = b.getInt();
		if (old > map.vertices.length) return null;
		double[] x = new double[old + fresh], y = new double[old + fresh];
		for (int i = 0; i < x.length; i++) {
			x[i] = i < old ? map.vertices[i].x : b.getInt() / 65536.0;
			y[i] = i < old ? map.vertices[i].y : b.getInt() / 65536.0;
		}
		Bsp r = new Bsp();
		int[] count = new int[b.getInt()];
		for (int i = 0; i < count.length; i++) count[i] = b.getInt();
		b.getInt();
		for (int n : count) {
			Leaf l = new Leaf();
			l.outline = new double[2 * n];
			for (int i = 0; i < n; i++) {
				int v = b.getInt();
				b.getInt();
				int line = type >= 2 ? b.getInt() : b.getShort() == -1 ? -1 : b.getShort(b.position() - 2) & 0xffff, side = b.get();
				// Stored clockwise, wanted the other way round.
				l.outline[2 * (n - 1 - i)] = x[v];
				l.outline[2 * (n - 1 - i) + 1] = y[v];
				if (l.sector == null && line != -1) l.sector = (side == 0 ? map.lines[line].front : map.lines[line].back).sector;
			}
			r.leaves.add(l);
		}
		r.nodes = b.getInt();
		r.parts = new double[4 * r.nodes];
		r.children = new int[2 * r.nodes];
		for (int i = 0; i < r.nodes; i++) {
			for (int k = 0; k < 4; k++) r.parts[4 * i + k] = type == 3 ? b.getInt() / 65536.0 : b.getShort();
			b.position(b.position() + 16);
			for (int k = 0; k < 2; k++) {
				int c = b.getInt();
				r.children[2 * i + k] = c < 0 ? ~(c & 0x7fffffff) : c;
			}
		}
		r.root = r.nodes > 0 ? r.nodes - 1 : ~0;
		return r;
	}

	private int split(List<Seg> segs, double[] region, List<Leaf> open) {
		Seg p = choose(segs);
		if (p == null) return leaf(segs, region, open);
		// Use the whole line, not the cut piece, so that rounding errors don't add up.
		Line w = first[p.line.index];
		double full = Math.hypot(w.dx, w.dy), dx = w.dx / full, dy = w.dy / full, px = w.v1.x, py = w.v1.y;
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
		parts[4 * n + 2] = w.dx;
		parts[4 * n + 3] = w.dy;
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

	/** The room of a thing from the map, by Doom's older rule: what lies exactly on a line goes to one side or the other by the line's direction (PointInSectorBuggy). */
	public Leaf leafOfThing(double x, double y) {
		int n = root;
		while (n >= 0) {
			double nx = parts[4 * n], ny = parts[4 * n + 1], dx = parts[4 * n + 2], dy = parts[4 * n + 3];
			boolean left = dx == 0 ? x <= nx ? dy > 0 : dy < 0 : dy == 0 ? y <= ny ? dx < 0 : dx > 0 : (y - ny) * dx >= dy * (x - nx);
			n = children[2 * n + (left ? 1 : 0)];
		}
		return leaves.get(~n);
	}

	public Leaf leafAt(double x, double y) {
		int n = root;
		while (n >= 0) {
			// Whole numbers only, as in GZDoom, so a narrow strip on the left still counts as right.
			double a = (x - parts[4 * n]) * parts[4 * n + 3] - (y - parts[4 * n + 1]) * parts[4 * n + 2];
			n = children[2 * n + (a > -1 ? 0 : 1)];
		}
		return leaves.get(~n);
	}

	public int nodeCount() { return nodes; }
}
