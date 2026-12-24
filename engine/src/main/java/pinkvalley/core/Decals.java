package pinkvalley.core;

import java.util.ArrayList;
import java.util.List;

/** Marks on walls. */
public final class Decals {
	private Decals() {}

	/** "along" is the distance from v1 on the side it is seen from, "z" its height. */
	public record Mark(String kind, Line line, int side, double along, double z, int color, int time) {}

	/** Newest last. The renderer draws them, the oldest go first when there are too many (GZDoom keeps 1024). */
	public static final List<Mark> marks = new ArrayList<>();

	static void spawn(Level level, String kind, Trace t, int color) { add(level, kind, t.line, t.side, t.pos.xy(), t.pos.z(), color); }

	static void missile(Actor m, Line l) {
		String d = m.zclass.info("decal");
		if (d != null && !d.isEmpty()) add(m.level, d.toLowerCase(java.util.Locale.ROOT), l, l.back == null ? 0 : l.sideOf(m.pos.x(), m.pos.y()), l.nearest(m.pos.x(), m.pos.y()), m.pos.z(), 0);
	}

	private static void add(Level level, String kind, Line l, int side, Vec2 at, double z, int color) {
		if (marks.size() >= 1024) marks.removeFirst();
		marks.add(new Mark(kind, l, side, Math.hypot(at.x() - l.v1.x, at.y() - l.v1.y), z, color, level.maptime));
	}
}
