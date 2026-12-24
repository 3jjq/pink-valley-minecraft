package pinkvalley.view;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import pinkvalley.core.Bsp;
import pinkvalley.core.F3DFloor;
import pinkvalley.core.Level;
import pinkvalley.core.Line;
import pinkvalley.core.Plane;
import pinkvalley.core.Poly;
import pinkvalley.core.Sector;
import pinkvalley.core.Side;
import pinkvalley.core.Vertex;

/**
 * The rooms of a level as triangles. What stands still is built once. A wall or room that changes moves over to a second set,
 * which is built anew for every picture with its position between two tics.
 */
public final class World {
	/** Rebuild everything once this many pieces have left the first set and nothing moved for a second. */
	private static final int MANY = 3000;
	private static final int PER_SECTOR = 6, PER_SIDE = 6;

	private record Range(Mesh mesh, int first, int count) {}

	public final Map<Skin, Mesh> fixed = new HashMap<>(), moving = new HashMap<>();
	/** See-through faces and gates of everything, only valid until the next frame. */
	final List<Face> clear = new ArrayList<>();
	final List<Walls.Gate> gates = new ArrayList<>();
	final Walls walls;

	private final Level level;
	private final Sector[] sectors;
	private final Side[] sides;
	/** A piece is a side, or a sector with all its floors and ceilings: number of sides + number of the sector. */
	private final List<Range>[] ranges;
	private final List<Face>[] clearOf;
	private final List<Walls.Gate>[] gatesOf;
	private final List<Bsp.Leaf>[] leaves;
	private final BitSet moved = new BitSet(), sliding = new BitSet();
	private final double[] sectorOld, sectorNow, sideOld, sideNow;
	private final int[] sectorHash, sideHash;
	private final Map<Vertex, double[]> corners = new HashMap<>();
	private final boolean[] changed;
	private int quiet;

	@SuppressWarnings("unchecked")
	public World(Level level, Looks looks) {
		this.level = level;
		walls = new Walls(level, looks);
		sectors = level.map.sectors;
		sides = level.map.sides;
		int n = sides.length + sectors.length;
		ranges = new List[n];
		clearOf = new List[n];
		gatesOf = new List[n];
		leaves = new List[sectors.length];
		for (Bsp.Leaf l : level.map.bsp.leaves) if (l.sector != null) {
			if (leaves[l.sector.index] == null) leaves[l.sector.index] = new ArrayList<>();
			leaves[l.sector.index].add(l);
		}
		sectorOld = new double[PER_SECTOR * sectors.length];
		sectorNow = new double[PER_SECTOR * sectors.length];
		sideOld = new double[PER_SIDE * sides.length];
		sideNow = new double[PER_SIDE * sides.length];
		sectorHash = new int[sectors.length];
		sideHash = new int[sides.length];
		changed = new boolean[n];
		for (Poly p : level.polys) for (Line l : p.lines) for (Side s : new Side[] {l.front, l.back}) if (s != null) {
			sliding.set(s.index);
			for (Vertex v : new Vertex[] {l.v1, l.v2}) corners.put(v, new double[] {v.x, v.y, v.x, v.y});
		}
		look(true);
		rebuild();
	}

	// ---- finding changes ----

	private static int hash(int h, double v) {
		long b = Double.doubleToRawLongBits(v);
		return h * 31 + (int) (b ^ b >>> 32);
	}

	private static int hash(int h, Object o) { return h * 31 + Objects.hashCode(o); }

	/** Runs over 0 to n on all processor cores. */
	private static void all(int n, java.util.function.IntConsumer each) {
		int part = 512;
		java.util.stream.IntStream.range(0, (n + part - 1) / part).parallel().forEach(p -> {
			for (int i = p * part, end = Math.min(n, i + part); i < end; i++) each.accept(i);
		});
	}

	private void look(boolean first) {
		// The level stands still meanwhile and every piece writes only its own places, so the order doesn't matter.
		all(sectors.length, i -> sector(i, first));
		all(sides.length, i -> side(i, first));
		boolean any = false;
		for (int i = 0; i < sectors.length; i++) if (changed[sides.length + i]) {
			any = true;
			touch(sectors[i]);
			for (Sector a : sectors[i].attached) touch(a);
		}
		for (int i = 0; i < sides.length; i++) if (changed[i]) {
			any = true;
			move(i);
			// Its middle texture may show on the sides of 3D floors.
			Side s = sides[i];
			if (s.line != null && s.line.special == 160 && s.sector != null) for (Sector a : s.sector.attached) touch(a);
		}
		corners.forEach((v, c) -> {
			c[0] = c[2];
			c[1] = c[3];
			c[2] = v.x;
			c[3] = v.y;
		});
		quiet = any ? 0 : quiet + 1;
	}

	private void sector(int i, boolean first) {
		Sector s = sectors[i];
		int o = PER_SECTOR * i, h = 0;
		for (int p = 0; p < 2; p++) {
			Sector.Surface q = s.surface[p];
			Plane w = s.plane(p);
			double[] v = {w.d, q.panX, q.panY};
			for (int k = 0; k < 3; k++) {
				sectorOld[o + 3 * p + k] = first ? v[k] : sectorNow[o + 3 * p + k];
				h = hash(h, sectorNow[o + 3 * p + k] = v[k]);
			}
			h = hash(hash(hash(hash(hash(h, w.a), w.b), w.c), q.height), q.texture);
			h = hash(hash(hash(hash(hash(h, q.scaleX), q.scaleY), q.angle), q.alpha), q.glowHeight);
			h = 31 * (31 * h + q.light) + q.glowColor;
		}
		h = 31 * (31 * (31 * (31 * h + s.lightlevel) + s.lightColor) + s.fadeColor) + s.fogDensity;
		for (F3DFloor f : s.ffloors) h = 31 * (31 * h + f.flags) + f.alpha;
		changed[sides.length + i] = h != sectorHash[i] && !first;
		sectorHash[i] = h;
	}

	private void side(int i, boolean first) {
		Side s = sides[i];
		int o = PER_SIDE * i, h = s.light;
		for (int k = 0; k < 3; k++) {
			sideOld[o + 2 * k] = first ? s.offsetX[k] : sideNow[o + 2 * k];
			sideOld[o + 2 * k + 1] = first ? s.offsetY[k] : sideNow[o + 2 * k + 1];
			h = hash(hash(h, sideNow[o + 2 * k] = s.offsetX[k]), sideNow[o + 2 * k + 1] = s.offsetY[k]);
			h = 31 * hash(hash(hash(h, s.scaleX[k]), s.scaleY[k]), s.texture[k]) + s.partLight[k];
		}
		if (s.line != null) h = hash(31 * (31 * h + (s.line.flags & (Line.TWO_SIDED | Line.PEG_TOP | Line.PEG_BOTTOM | Line.WRAP_MIDTEX | Line.ADD_TRANS))) + (s.line.special == 182 ? 1 : 0), s.line.alpha);
		changed[i] = h != sideHash[i] && !first;
		sideHash[i] = h;
	}

	/** Takes a room and its walls out of the first set. */
	private void touch(Sector s) {
		move(sides.length + s.index);
		for (Line l : s.lines) {
			if (l.front != null) move(l.front.index);
			if (l.back != null) move(l.back.index);
		}
	}

	private void move(int piece) {
		if (moved.get(piece)) return;
		moved.set(piece);
		if (ranges[piece] != null) for (Range r : ranges[piece]) r.mesh.erase(r.first, r.count);
		ranges[piece] = null;
		clearOf[piece] = null;
		gatesOf[piece] = null;
	}

	/** Call after every tic. */
	public void tick() {
		look(false);
		if (moved.cardinality() > MANY && quiet > 35) rebuild();
	}

	// ---- building ----

	private void rebuild() {
		fixed.clear();
		moved.clear();
		moved.or(sliding);
		for (int i = 0; i < ranges.length; i++) {
			ranges[i] = null;
			clearOf[i] = null;
			gatesOf[i] = null;
			if (moved.get(i)) continue;
			int piece = i;
			build(i, f -> {
				if (f.skin.style().sorted()) {
					if (clearOf[piece] == null) clearOf[piece] = new ArrayList<>(2);
					clearOf[piece].add(f);
					return;
				}
				Mesh m = fixed.computeIfAbsent(f.skin, k -> new Mesh());
				if (ranges[piece] == null) ranges[piece] = new ArrayList<>(3);
				ranges[piece].add(new Range(m, m.size, f.corners()));
				f.into(m);
			}, g -> {
				if (gatesOf[piece] == null) gatesOf[piece] = new ArrayList<>(1);
				gatesOf[piece].add(g);
			});
		}
		for (Mesh m : fixed.values()) m.version++;
	}

	private void build(int piece, Consumer<Face> out, Consumer<Walls.Gate> gates) {
		if (piece >= sides.length) {
			List<Bsp.Leaf> l = leaves[piece - sides.length];
			if (l == null) return;
			for (Bsp.Leaf i : l) walls.leaf(i, out);
			// shortcut: only looked up when this room changes, not when a neighbour does, touch the neighbours too if a lid ever goes stale.
			Sector[] lid = walls.lids(sectors[piece - sides.length]);
			for (int p = 0; p < 2; p++) if (lid[p] != null) for (Bsp.Leaf i : l) walls.lid(i, lid[p], p, out);
			return;
		}
		Side s = sides[piece];
		if (s.line == null || s.sector == null) return;
		// shortcut: a sliding wall takes the light and height of the room its middle is in, cut it at room borders if one ever spans two.
		Sector around = sliding.get(piece) ? level.sectorAt((s.line.v1.x + s.line.v2.x) / 2, (s.line.v1.y + s.line.v2.y) / 2) : null;
		walls.side(s, around, out, gates);
	}

	/** All faces of one side as they are now, for marks on it. */
	void faces(Side s, Consumer<Face> out) { build(s.index, out, g -> { }); }

	/** Moves everything to its place at "t" between the last two tics (0 to 1), or back with 1. */
	void place(double t) {
		for (int i = 0; i < sectors.length; i++) {
			int o = PER_SECTOR * i;
			for (int p = 0; p < 2; p++) {
				int k = o + 3 * p;
				if (sectorOld[k] != sectorNow[k]) sectors[i].plane(p).d = mix(sectorOld[k], sectorNow[k], t);
				if (sectorOld[k + 1] != sectorNow[k + 1]) sectors[i].surface[p].panX = mix(sectorOld[k + 1], sectorNow[k + 1], t);
				if (sectorOld[k + 2] != sectorNow[k + 2]) sectors[i].surface[p].panY = mix(sectorOld[k + 2], sectorNow[k + 2], t);
			}
		}
		for (int i = moved.nextSetBit(0); i >= 0 && i < sides.length; i = moved.nextSetBit(i + 1)) for (int k = 0; k < 3; k++) {
			int o = PER_SIDE * i + 2 * k;
			if (sideOld[o] != sideNow[o]) sides[i].offsetX[k] = mix(sideOld[o], sideNow[o], t);
			if (sideOld[o + 1] != sideNow[o + 1]) sides[i].offsetY[k] = mix(sideOld[o + 1], sideNow[o + 1], t);
		}
		corners.forEach((v, c) -> {
			v.x = mix(c[0], c[2], t);
			v.y = mix(c[1], c[3], t);
		});
	}

	private static double mix(double a, double b, double t) { return t == 1 ? b : a + (b - a) * t; }

	/** Builds what moves. The level must be at its place for this picture. */
	void frame() {
		for (Mesh m : moving.values()) m.clear();
		clear.clear();
		gates.clear();
		for (int i = moved.nextSetBit(0); i >= 0; i = moved.nextSetBit(i + 1)) build(i, f -> {
			if (f.skin.style().sorted()) clear.add(f);
			else f.into(moving.computeIfAbsent(f.skin, k -> new Mesh()));
		}, gates::add);
		for (List<Face> l : clearOf) if (l != null) clear.addAll(l);
		for (List<Walls.Gate> l : gatesOf) if (l != null) gates.addAll(l);
	}

	boolean moves(int piece) { return moved.get(piece); }
	public int movingPieces() { return moved.cardinality(); }
}
