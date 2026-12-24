package pinkvalley.core;

/** Putting an actor somewhere else at once. Ported from GZDoom's p_map.cpp. */
final class Teleport {
	private Teleport() {}

	static final int DEST_FOG = 1, SOURCE_FOG = 2, KEEP_ANGLE = 4, KEEP_HEIGHT = 16, ROTATE_BOOM = 32, ROTATE_BOOM_INVERSE = 64;

	/** Sends an actor to a map spot, by the spot's number and/or the tag of its sector. */
	static boolean toSpot(Level v, int tid, int tag, Line line, boolean back, Actor a, int flags) {
		if (a == null || a.bNOTELEPORT || back) return false;
		Actor to = Specials.destination(v, tid, tag, a.player != null && a.player.mo == a);
		if (to == null) return false;
		boolean boom = line != null && (flags & (ROTATE_BOOM | ROTATE_BOOM_INVERSE)) != 0;
		double turn = 0;
		Vec2 vel = Vec2.ZERO;
		if (boom) {
			turn = line.angle() - to.angle + 90;
			if ((flags & ROTATE_BOOM_INVERSE) != 0) turn = -turn;
			vel = a.vel.xy();
		}
		if (!send(a, to.pos.xy(), boom || to.zclass.isA("teleportdest2") ? to.pos.z() : Level.ON_FLOOR, to.angle, flags)) return false;
		if (boom) {
			a.angle += turn;
			a.vel = a.vel.withXy(Actor.RotateVector(vel, turn));
		}
		if (vel.equals(Vec2.ZERO) && a.player != null && a.player.mo == a) a.PlayIdle();
		return true;
	}

	private static boolean send(Actor a, Vec2 at, double z, double angle, int flags) {
		Vec3 old = a.pos;
		double above = a.pos.z() - a.floorZ, speed = a.vel.xy().length();
		PlayerInfo p = a.player != null && a.player.mo == a ? a.player : null;
		Sector s = a.level.sectorAt(at.x(), at.y());
		double floor = s.floorplane.z(at.x(), at.y()), ceiling = s.ceilingplane.z(at.x(), at.y());
		if ((flags & KEEP_HEIGHT) != 0) z = floor + above;
		else if (z == Level.ON_FLOOR) z = p != null && a.bNOGRAVITY && above != 0 || p == null && a.bMISSILE ? Math.min(floor + above, ceiling - a.height) : floor;
		if (!move(a, at.at(z), false, true)) return false;
		if (p != null) p.viewz = a.pos.z() + p.viewheight;
		boolean keep = (flags & KEEP_ANGLE) != 0;
		if (!keep) a.angle = angle;
		if ((flags & SOURCE_FOG) != 0) fog(a, a.telefogSourceType, old);
		if ((flags & DEST_FOG) != 0) fog(a, a.telefogDestType, a.pos.plus(Vec2.polar(a.angle, 20).x(), Vec2.polar(a.angle, 20).y(), 0));
		if (a.player != null && ((flags & DEST_FOG) != 0 || !keep)) a.reactionTime = 18;
		if (a.bMISSILE) a.VelFromAngle(speed, a.angle);
		else if (!keep) {
			a.vel = Vec3.ZERO;
			if (p != null) p.vel = Vec2.ZERO;
		}
		return true;
	}

	private static void fog(Actor a, pinkvalley.script.ZClass type, Vec3 at) {
		if (type == null) return;
		Actor f = Actor.Spawn(type, at.plusZ(a.bMISSILE ? 0 : Globals.gameinfo.telefogheight), 1);
		f.target = a;
	}

	/** Comes out of another line without the player noticing. */
	static boolean toLine(Level v, Line from, boolean back, Actor a, int id, boolean reverse) {
		if (back || a == null || a.bNOTELEPORT || from == null || from.back == null) return false;
		for (Line l : v.map.lines) {
			if (l == from || l.back == null || !l.hasId(id)) continue;
			Vec2 rel = a.pos.xy().minus(new Vec2(from.v1.x, from.v1.y)), dir = new Vec2(from.dx, from.dy);
			double at = Math.clamp(rel.dot(dir) / dir.lengthSquared(), 0, 1);
			Vec2 off = rel.minus(dir.times(at));
			double turn = l.angle() - from.angle();
			if (!reverse) {
				turn += 180;
				at = 1 - at;
			}
			Vec2 p = Actor.RotateVector(off, turn).plus(new Vec2(l.v1.x + at * l.dx, l.v1.y + at * l.dy));
			PlayerInfo pl = a.player != null && a.player.mo == a ? a.player : null;
			boolean down = l.front.sector.floorplane.z(p.x(), p.y()) < l.back.sector.floorplane.z(p.x(), p.y());
			int side = reverse || pl != null && down ? 1 : 0;
			// Rounding may have put it on the wrong side.
			for (int i = 10; i > 0 && l.sideOf(p.x(), p.y()) != side; i--) {
				if (Math.abs(from.dx) > Math.abs(from.dy)) p = p.withY(p.y() - (from.dx < 0 != (side == 1) ? -Move.EPSILON : Move.EPSILON));
				else p = p.withX(p.x() + (from.dy < 0 != (side == 1) ? -Move.EPSILON : Move.EPSILON));
			}
			double z = a.pos.z() - a.floorZ + (down ? l.back : l.front).sector.floorplane.z(p.x(), p.y());
			if (!move(a, p.at(z), false, true)) return false;
			a.angle += turn;
			a.vel = a.vel.withXy(Actor.RotateVector(a.vel.xy(), turn));
			if (pl != null) {
				pl.vel = Actor.RotateVector(pl.vel, turn);
				pl.viewz = a.pos.z() + pl.viewheight;
			}
			return true;
		}
		return false;
	}

	static boolean move(Actor a, Vec3 to, boolean telefrag, boolean modify) {
		boolean frags = (a.bTELESTOMP || telefrag) && !a.bNOTELESTOMP;
		Move.takeSpecials();
		for (Actor o : a.level.blockmap.things(to.x(), to.y(), a.radius)) {
			if (!o.bSHOOTABLE || o == a || o.bTHRUACTORS || a.bTHRUACTORS || Move.sharesThruBits(o, a)) continue;
			double d = o.radius + a.radius;
			if (Math.abs(o.pos.x() - to.x()) >= d || Math.abs(o.pos.y() - to.y()) >= d) continue;
			if (a.bTHRUSPECIES && a.GetSpecies().equals(o.GetSpecies())) continue;
			if ((a.bCANPASS || o.bACTLIKEBRIDGE) && !(o.bDONTOVERLAP && a.bDONTOVERLAP) && (to.z() > o.top() || to.z() + a.height < o.pos.z())) continue;
			if (!Move.canCollide(a, o) || (a.zclass.isA("inventory") || a.bTELESTOMP) && !a.bSOLID && (o.bISMONSTER || o.player != null)) continue;
			if (frags && !o.bNOTELEFRAG || o.bALWAYSTELEFRAG) {
				Combat.damage(o, a, a, Combat.TELEFRAG, "telefrag", Combat.THRUSTLESS, 0);
				continue;
			}
			return false;
		}
		if (!modify) return true;
		Sector old = a.curSector;
		a.unlink();
		a.pos = a.prev = to;
		a.link();
		Move.findFloorCeiling(a, 0);
		a.blockingLine = null;
		a.teleported = true;
		if (!a.bINTRYMOVE) Specials.sectorChanged(a, old);
		return true;
	}
}
