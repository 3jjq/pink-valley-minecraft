package pinkvalley.core;

/** Going through a line that leads to another line. */
public final class Portal {
	private Portal() {}

	/** How far directions turn, in degrees. */
	public static double turn(Line l) { return l.portalTarget.angle() - l.angle() + 180; }

	public static Vec2 move(Line l, Vec2 p) {
		Vec2 r = Actor.RotateVector(new Vec2(p.x() - l.v1.x, p.y() - l.v1.y), turn(l));
		return new Vec2(r.x() + l.portalTarget.v2.x, r.y() + l.portalTarget.v2.y);
	}

	public static double rise(Line l) {
		if (l.portalAlign == 0) return 0;
		int p = l.portalAlign - 1;
		Line d = l.portalTarget;
		return d.front.sector.plane(p).z(d.v2.x, d.v2.y) - l.front.sector.plane(p).z(l.v1.x, l.v1.y);
	}
}
