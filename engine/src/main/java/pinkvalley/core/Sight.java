package pinkvalley.core;

import pinkvalley.script.Rng;

/** Whether one actor can see another. Ported from GZDoom's p_sight.cpp. */
final class Sight {
	static final int IGNORE_VISIBILITY = 1, SEE_PAST_SHOOTABLE_LINES = 2, SEE_PAST_BLOCK_EVERYTHING = 4, IGNORE_WATER = 8;
	private static final int ACS_EXECUTE = 80, ACS_EXECUTE_ALWAYS = 226;

	private final Actor to;
	private final Vec3 eye;
	private final int flags;
	private double top, bottom, lastTop, lastBottom;
	private Sector last;
	private int seeThrough = F3DFloor.SEETHROUGH;

	private Sight(Actor from, Actor to, int flags) {
		this.to = to;
		this.flags = flags;
		eye = from.pos.plusZ(from.height * 0.75);
		bottom = to.pos.z() - eye.z();
		top = bottom + to.height;
		lastTop = lastBottom = eye.z();
		last = from.curSector;
	}

	static boolean check(Actor from, Actor to, int flags) {
		if (from == null || to == null) return false;
		boolean visible = (flags & IGNORE_VISIBILITY) != 0;
		if (to.bMVISBLOCKED && !visible) return false;
		if (!visible && (to.bINVISIBLE || to.bMINVISIBLE || to.renderStyle == 0 || to.alpha == 0) && Rng.get("checksight").next() > 50) return false;
		return new Sight(from, to, flags).look();
	}

	private boolean ignored(F3DFloor f) { return (f.flags & F3DFloor.SEETHROUGH) == seeThrough || !f.is(F3DFloor.EXISTS) || (flags & IGNORE_WATER) != 0 && !f.is(F3DFloor.SOLID); }

	private boolean look() {
		double x = eye.x(), y = eye.y();
		for (F3DFloor f : last.ffloors) {
			if (!f.is(F3DFloor.EXISTS) || (flags & IGNORE_WATER) != 0 && !f.is(F3DFloor.SOLID)) continue;
			if (eye.z() < f.top.z(x, y) && eye.z() >= f.bottom.z(x, y)) {
				seeThrough = f.flags & F3DFloor.SEETHROUGH;
				break;
			}
		}
		for (Traverse.Cross c : Traverse.lines(to.level, x, y, to.pos.x() - x, to.pos.y() - y)) if (!pass(c)) return false;
		if (last == to.curSector) for (F3DFloor f : last.ffloors) {
			if (ignored(f)) continue;
			double b = f.bottom.z(to.pos.x(), to.pos.y()), t = f.top.z(to.pos.x(), to.pos.y()), hi = top + eye.z(), lo = bottom + eye.z();
			if (lastTop <= b && hi > b && lastBottom <= b && lo > b || lastBottom >= t && lo < t && lastTop >= t && hi < t) return false;
		}
		return true;
	}

	private boolean blocks(Line l) {
		if (l.back == null || !l.is(Line.TWO_SIDED) || l.is(Line.BLOCK_SIGHT)) return true;
		if (!l.is(Line.BLOCK_EVERYTHING)) return false;
		if ((flags & SEE_PAST_BLOCK_EVERYTHING) == 0) return true;
		return (flags & SEE_PAST_SHOOTABLE_LINES) == 0 && ((l.activation & Line.IMPACT) == 0 || l.special != ACS_EXECUTE && l.special != ACS_EXECUTE_ALWAYS || l.args[1] != 0);
	}

	private boolean pass(Traverse.Cross c) {
		Line l = c.line();
		double f = c.frac(), x = eye.x() + (to.pos.x() - eye.x()) * f, y = eye.y() + (to.pos.y() - eye.y()) * f;
		if (blocks(l)) return false;
		Sector a = l.front.sector, b = l.back.sector;
		double lo = Math.max(a.floorplane.z(x, y), b.floorplane.z(x, y)), hi = Math.min(a.ceilingplane.z(x, y), b.ceilingplane.z(x, y));
		if (lo >= hi) return false;
		if (f == 0) return true;
		bottom = Math.max(bottom, (lo - eye.z()) / f);
		top = Math.min(top, (hi - eye.z()) / f);
		// Nobody looks through portals, GZDoom only follows linked ones.
		if (l.portalTarget != null || top <= bottom) return false;
		if (a.ffloors.isEmpty() && b.ffloors.isEmpty()) last = null;
		else {
			int side = l.sideOf(eye.x(), eye.y());
			for (int i = 0; i < 2; i++) if (!floors(i == 0 ? a : b, i == 0 ? b : a, side == i, f, x, y)) return false;
			last = side == 0 ? b : a;
		}
		lastTop = top * f + eye.z();
		lastBottom = bottom * f + eye.z();
		return true;
	}

	private boolean floors(Sector s, Sector other, boolean near, double frac, double x, double y) {
		double tz = top * frac + eye.z(), bz = bottom * frac + eye.z();
		for (F3DFloor f : s.ffloors) {
			if (ignored(f)) continue;
			double b = f.bottom.z(x, y), t = f.top.z(x, y), high = (t - eye.z()) / frac, low = (b - eye.z()) / frac;
			if (high >= top) {
				if (low <= bottom) return false;
				top = Math.min(top, low);
			} else if (low <= bottom) bottom = Math.max(bottom, high);
			else for (F3DFloor o : other.ffloors) {
				if (ignored(o)) continue;
				double ob = o.bottom.z(x, y), ot = o.top.z(x, y);
				if (ob >= b && ob <= t || ot <= t && ot >= b || ot >= t && ob <= b) return false;
			}
			if (s == last && near) {
				if (lastTop <= b && tz > t) top = low;
				if (lastBottom >= t && bz < t) bottom = high;
			}
			if (top <= bottom) return false;
		}
		return true;
	}
}
