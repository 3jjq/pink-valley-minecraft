package pinkvalley.core;

import java.util.Arrays;

public final class Line {
	public static final int BLOCKING = 1, BLOCK_MONSTERS = 2, TWO_SIDED = 4, PEG_TOP = 8, PEG_BOTTOM = 0x10, SECRET = 0x20, BLOCK_SOUND = 0x40,
		DONT_DRAW = 0x80, MAPPED = 0x100, REPEAT = 0x200, MONSTERS_CAN_ACTIVATE = 0x2000, BLOCK_PLAYERS = 0x4000, BLOCK_EVERYTHING = 0x8000,
		RAILING = 0x20000, BLOCK_FLOATERS = 0x40000, CLIP_MIDTEX = 0x80000, ADD_TRANS = 0x400, WRAP_MIDTEX = 0x100000, FIRST_SIDE_ONLY = 0x800000,
		BLOCK_PROJECTILE = 0x1000000, BLOCK_USE = 0x2000000, BLOCK_SIGHT = 0x4000000, BLOCK_HITSCAN = 0x8000000, BLOCK_LAND_MONSTERS = 0x20000000;
	public static final int CROSS = 1, USE = 2, MONSTER_CROSS = 4, IMPACT = 8, PUSH = 16, MISSILE_CROSS = 32, USE_THROUGH = 64, ANY_CROSS = 128, MONSTER_USE = 256, MONSTER_PUSH = 512, USE_BACK = 1024, WALKING = 2048;

	public final int index;
	public final Vertex v1, v2;
	public double dx, dy;
	public int flags, activation, special, lock;
	public final int[] args = new int[5];
	public int[] ids = {};
	public double alpha = 1;
	public Side front, back;
	public int validcount, portalType = -1, portalAlign;
	/** Mirror or portal on the front side, if any. */
	public Line portalTarget;

	public Line(int index, Vertex v1, Vertex v2) {
		this.index = index;
		this.v1 = v1;
		this.v2 = v2;
		dx = v2.x - v1.x;
		dy = v2.y - v1.y;
	}

	public double left() { return Math.min(v1.x, v2.x); }
	public double right() { return Math.max(v1.x, v2.x); }
	public double bottom() { return Math.min(v1.y, v2.y); }
	public double top() { return Math.max(v1.y, v2.y); }
	/** Direction from v1 to v2 in degrees. */
	public double angle() { return Math.toDegrees(Math.atan2(dy, dx)); }
	/** Things can walk and shoot through it (teleport and interactive portals). */
	public boolean passable() { return portalTarget != null && portalType >= 1; }

	/** Side of a box this line runs past, or -1 when it cuts through. */
	public int sideOfBox(double cx, double cy, double r) {
		boolean p1, p2;
		if (dx == 0) {
			p1 = cx + r < v1.x;
			p2 = cx - r < v1.x;
			if (dy < 0) { p1 = !p1; p2 = !p2; }
		} else if (dy == 0) {
			p1 = cy + r > v1.y;
			p2 = cy - r > v1.y;
			if (dx < 0) { p1 = !p1; p2 = !p2; }
		} else if (dx * dy >= 0) {
			p1 = sideOf(cx - r, cy + r) == 1;
			p2 = sideOf(cx + r, cy - r) == 1;
		} else {
			p1 = sideOf(cx + r, cy + r) == 1;
			p2 = sideOf(cx - r, cy - r) == 1;
		}
		return p1 == p2 ? p1 ? 1 : 0 : -1;
	}

	/** Whether the line goes through the inside of a box around a point. */
	public boolean cuts(double cx, double cy, double r) {
		return cx - r < right() && cx + r > left() && cy + r > bottom() && cy - r < top() && sideOfBox(cx, cy, r) == -1;
	}

	/** Point on the line closest to a position. */
	public Vec2 nearest(double x, double y) {
		double t = Math.clamp(((x - v1.x) * dx + (y - v1.y) * dy) / (dx * dx + dy * dy), 0, 1);
		return new Vec2(v1.x + dx * t, v1.y + dy * t);
	}

	public Sector frontSector() { return front == null ? null : front.sector; }
	public Sector backSector() { return back == null ? null : back.sector; }
	public boolean is(int flag) { return (flags & flag) != 0; }

	/** 0 = front (right of v1 to v2), 1 = back. */
	public int sideOf(double x, double y) {
		return (y - v1.y) * dx + (v1.x - x) * dy > 0 ? 1 : 0;
	}

	public boolean hasId(int id) {
		for (int i : ids) if (i == id) return true;
		return false;
	}

	public void addId(int id) {
		if (hasId(id)) return;
		ids = Arrays.copyOf(ids, ids.length + 1);
		ids[ids.length - 1] = id;
	}
}
