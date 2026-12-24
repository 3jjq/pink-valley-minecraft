package pinkvalley.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Collision and movement, ported from GZDoom's p_map.cpp and p_mobj.cpp. The order of the checks matters. */
final class Move {
	private Move() {}

	static final int ONLY_SPAWN_POS = 1, SAME_SECTOR = 2, ONLY_3D = 4, RESTRICT_3D = 8;
	static final double EPSILON = 1 / 65536.0, FRICTION = 0xe800 / 65536.0, FRICTION_FLY = 0xeb00 / 65536.0;
		/** A special line or portal the last check ran into, seen from the new and the old place. */
	private record Hit(Line line, Vec2 to, Vec2 from) {}
	private static final Deque<Hit> specials = new ArrayDeque<>();
	private static final List<Hit> portals = new ArrayList<>();

	/** Special lines the last move ran into, the latest first. */
	static List<Line> takeSpecials() {
		List<Line> l = new ArrayList<>();
		for (Hit h : specials.reversed()) l.add(h.line);
		specials.clear();
		return l;
	}

	// ---- floors and ceilings ----

	/** 3D floor under a height, or null when it is the sector's own floor. */
	static F3DFloor floorBelow(Sector s, double x, double y, double z, int flags, double step) {
		double real = s.floorplane.z(x, y);
		for (F3DFloor f : s.ffloors) {
			if (!f.solid()) continue;
			double t = f.top.z(x, y), b = f.bottom.z(x, y);
			if (t > real && (z >= t || (flags & RESTRICT_3D) == 0 && b < z && t < z + step)) return f;
		}
		return null;
	}

	static F3DFloor ceilingAbove(Sector s, double x, double y, double bottom, double top) {
		double real = s.ceilingplane.z(x, y);
		for (int i = s.ffloors.size() - 1; i >= 0; i--) {
			F3DFloor f = s.ffloors.get(i);
			if (!f.solid()) continue;
			double b = f.bottom.z(x, y), mid = b + (f.top.z(x, y) - b) / 2;
			if (b < real && Math.abs(bottom - mid) > Math.abs(top - mid)) return f;
		}
		return null;
	}

	private static void floorCeiling(FCheckPosition tm, Sector s, int flags) {
		double x = tm.pos.x(), y = tm.pos.y(), z = tm.pos.z();
		F3DFloor c = ceilingAbove(s, x, y, z, z + tm.thing.height), f = floorBelow(s, x, y, z, flags, tm.thing.maxStepHeight);
		tm.cursector = tm.floorsector = tm.ceilingsector = s;
		tm.ceilingz = c == null ? s.ceilingplane.z(x, y) : c.bottom.z(x, y);
		tm.floorz = tm.dropoffz = f == null ? s.floorplane.z(x, y) : f.top.z(x, y);
		tm.floorpic = f == null ? s.surface[Sector.FLOOR].texture : f.topSurface.texture;
		tm.ceilingpic = c == null ? s.surface[Sector.CEILING].texture : c.bottomSurface.texture;
	}

	static void findFloorCeiling(Actor a, int flags) {
		boolean spawn = (flags & ONLY_SPAWN_POS) != 0;
		if (spawn) flags |= RESTRICT_3D;
		FCheckPosition tm = new FCheckPosition();
		tm.thing = a;
		tm.pos = a.pos;
		floorCeiling(tm, (flags & SAME_SECTOR) != 0 ? a.curSector : a.level.sectorAt(a.pos.x(), a.pos.y()), flags);
		// At its spawn position only the place itself counts, not what the edges of the box touch.
		if (!spawn) edges(tm, flags);
		a.floorZ = tm.floorz;
		a.dropoffZ = tm.dropoffz;
		a.ceilingZ = tm.ceilingz;
		a.floorpic = tm.floorpic;
		a.floorsector = tm.floorsector;
		a.ceilingpic = tm.ceilingpic;
		a.ceilingsector = tm.ceilingsector;
	}

	/** Narrows floor and ceiling down to what the whole box touches. */
	private static void edges(FCheckPosition tm, int flags) {
		double x = tm.pos.x(), y = tm.pos.y(), r = tm.thing.radius;
		for (Line l : tm.thing.level.blockmap.lines(x, y, r)) {
			if (l.back == null || !l.cuts(x, y, r)) continue;
			Vec2 ref = refPoint(l, tm.pos.xy());
			Opening o = Opening.of(tm.thing, l, ref.x(), ref.y(), tm.pos.xy(), flags);
			if (o.top < tm.ceilingz) {
				tm.ceilingz = o.top;
				tm.ceilingsector = o.topsec;
			}
			if (o.bottom > tm.floorz) {
				tm.floorz = o.bottom;
				tm.floorsector = o.bottomsec;
			}
			if (o.lowfloor < tm.dropoffz) tm.dropoffz = o.lowfloor;
		}
	}

	/** Where on a line its heights are measured. */
	private static Vec2 refPoint(Line l, Vec2 pos) {
		Sector f = l.front.sector, b = l.back.sector;
		boolean exact = f.floorplane.sloped() || b.floorplane.sloped() || f.ceilingplane.sloped() || b.ceilingplane.sloped() || !f.ffloors.isEmpty() || !b.ffloors.isEmpty();
		return exact ? l.nearest(pos.x(), pos.y()) : pos;
	}

	// ---- checking a position ----

	static boolean blocks(Line l, Actor a) {
		if (l.is(Line.BLOCKING | Line.BLOCK_EVERYTHING)) return true;
		if (!a.bNOBLOCKMONST && l.is(Line.BLOCK_MONSTERS)) return true;
		return a.bFLOAT && l.is(Line.BLOCK_FLOATERS);
	}

	private static boolean checkLine(Line l, FCheckPosition tm, boolean fit) {
		Actor a = tm.thing;
		double x = tm.pos.x(), y = tm.pos.y();
		if (!l.cuts(x, y, a.radius)) return true;
		if (l.back == null) {
			if (a.bBLASTED) Combat.damage(a, null, null, a.mass >> 5, "melee", 0, 0);
			if (fit) a.blockingLine = l;
			push(l, 0, a, null);
			return false;
		}
		boolean projectile = a.bMISSILE || a.bMBFBOUNCER, rail = false;
		int stops = Line.BLOCK_EVERYTHING | Line.BLOCK_PROJECTILE | (a.bBLOCKASPLAYER ? Line.BLOCK_PLAYERS | Line.BLOCKING : 0);
		if (!projectile || l.is(stops)) {
			if (l.is(Line.RAILING)) rail = true;
			else if (blocks(l, a) || projectile && l.is(Line.BLOCK_PROJECTILE)) {
				if (a.bBLASTED) Combat.damage(a, null, null, a.mass >> 5, "melee", 0, 0);
				if (fit) a.blockingLine = l;
				push(l, l.sideOf(x, y), a, null);
				return false;
			}
		}
		Vec2 ref = refPoint(l, tm.pos.xy());
		Opening o = Opening.of(a, l, ref.x(), ref.y(), tm.pos.xy());
		// Never up or down slopes that are too steep.
		if (!a.bDROPOFF && !a.bNOGRAVITY && !a.bNOCLIP && o.frontfloor.c < a.maxSlopeSteepness != o.backfloor.c < a.maxSlopeSteepness) return false;
		if (o.frontfloor.same(o.backfloor)) o.bottom = Math.min(o.bottom, o.frontfloor.z(x, y));
		if (rail) o.bottom += 32;
		if (fit) {
			if (o.top < tm.ceilingz) {
				tm.ceilingz = o.top;
				tm.ceilingsector = o.topsec;
				tm.ceilingpic = o.ceilingpic;
				tm.ceilingline = l;
				a.blockingLine = l;
				if (o.topffloor != null) a.blocking3DFloor = o.topffloor.model;
			}
			if (o.bottom > tm.floorz) {
				tm.floorz = o.bottom;
				tm.floorsector = o.bottomsec;
				tm.floorpic = o.floorpic;
				a.blockingLine = l;
				if (o.bottomffloor != null) a.blocking3DFloor = o.bottomffloor.model;
			}
			if (o.lowfloor < tm.dropoffz) tm.dropoffz = o.lowfloor;
		}
		if (l.special != 0) specials.addLast(new Hit(l, tm.pos.xy(), a.pos.xy()));
		if (l.portalTarget != null) portals.add(new Hit(l, tm.pos.xy(), a.pos.xy()));
		return true;
	}

	static boolean checkPosition(Actor a, Vec2 pos, FCheckPosition tm, boolean actorsOnly) {
		double real = a.height, x = pos.x(), y = pos.y(), z = a.pos.z();
		tm.thing = a;
		tm.pos = new Vec3(x, y, z);
		Sector s = tm.cursector = tm.floorsector = tm.ceilingsector = a.level.sectorAt(x, y);
		tm.ceilingline = a.blockingLine = null;
		tm.floorz = tm.dropoffz = s.floorplane.z(x, y);
		tm.floorpic = s.surface[Sector.FLOOR].texture;
		tm.ceilingz = s.ceilingplane.z(x, y);
		tm.ceilingpic = s.surface[Sector.CEILING].texture;
		double top = a.height > 0 ? a.top() : z + 1;
		for (F3DFloor f : s.ffloors) {
			if (!f.solid()) continue;
			double b = f.bottom.z(x, y), t = f.top.z(x, y), mid = b + (t - b) / 2;
			boolean above = Math.abs(z - mid) < Math.abs(top - mid);
			if (t > tm.floorz && above) {
				tm.floorz = tm.dropoffz = t;
				tm.floorpic = f.topSurface.texture;
			}
			if (b < tm.ceilingz && !above) {
				tm.ceilingz = b;
				tm.ceilingpic = f.bottomSurface.texture;
			}
		}
		specials.clear();
		portals.clear();
		if (a.bNOCLIP && !a.bSKULLFLY) return true;
		a.blockingMobj = null;
		Actor blocker = null;
		// Players also look at what they could step up to.
		if (a.player != null) a.height = real + a.maxStepHeight;
		tm.stepthing = null;
		if (!a.bTHRUACTORS) for (Actor o : a.level.blockmap.things(x, y, a.radius)) {
			if (o.bDestroyed || checkThing(o, tm)) continue;
			Actor b = a.blockingMobj;
			if (b != null && b.player == null && !a.bFLOAT && !a.bMISSILE && !a.bSKULLFLY && b.top() - z <= a.maxStepHeight) {
				// Could step onto it: go on looking for something higher.
				if (blocker == null || b.pos.z() > blocker.pos.z()) blocker = b;
				a.blockingMobj = null;
			} else if (b != null && a.player != null && a.top() - b.pos.z() <= a.maxStepHeight) {
				if (blocker != null) {
					a.height = real;
					return false;
				}
				// Only touched because of the extra height.
				a.blockingMobj = null;
			} else {
				a.height = real;
				return false;
			}
		}
		specials.clear();
		portals.clear();
		a.blockingMobj = null;
		a.height = real;
		if (actorsOnly || a.bNOCLIP) return (a.blockingMobj = blocker) == null;
		double thingDropoff = tm.floorz;
		tm.floorz = tm.dropoffz;
		boolean good = true;
		for (Line l : a.level.blockmap.lines(x, y, a.radius)) {
			boolean ok = checkLine(l, tm, good);
			good &= ok;
			if (ok && l.passable() && checkPortal(l, tm)) a.blockingLine = l;
		}
		if (!good || tm.ceilingz - tm.floorz < a.height) return false;
		if (tm.stepthing != null) tm.dropoffz = thingDropoff;
		return (a.blockingMobj = blocker) == null;
	}

	/** Heights on the other side of a portal the box reaches through. */
	private static boolean checkPortal(Line l, FCheckPosition tm) {
		Actor a = tm.thing;
		double x = tm.pos.x(), y = tm.pos.y();
		if (!l.cuts(x, y, a.radius)) return false;
		Vec2 p = Portal.move(l, tm.pos.xy());
		double dz = Portal.rise(l);
		boolean changed = false;
		a.pos = a.pos.plusZ(dz);
		for (Line n : a.level.blockmap.lines(p.x(), p.y(), a.radius)) {
			if (n.back == null || !n.cuts(p.x(), p.y(), a.radius)) continue;
			Vec2 ref = refPoint(n, p);
			Opening o = Opening.of(a, n, ref.x(), ref.y(), p);
			if (o.top - dz < tm.ceilingz) {
				tm.ceilingz = o.top - dz;
				tm.ceilingpic = o.ceilingpic;
				changed = true;
			}
			if (o.bottom - dz > tm.floorz) {
				tm.floorz = o.bottom - dz;
				tm.floorpic = o.floorpic;
				changed = true;
			}
			if (o.lowfloor - dz < tm.dropoffz) tm.dropoffz = o.lowfloor - dz;
		}
		a.pos = a.pos.plusZ(-dz);
		return changed;
	}

	static boolean canCollide(Actor a, Actor b) { return a.CanCollideWith(b, false) && b.CanCollideWith(a, true); }

	static void collided(Actor a, Actor b) {
		a.CollidedWith(b, false);
		b.CollidedWith(a, true);
	}

	static boolean sharesThruBits(Actor a, Actor b) { return (a.thruBits & b.thruBits) != 0 && (a.bALLOWTHRUBITS || b.bALLOWTHRUBITS); }

	/** True when "o" does not stop the moving actor. */
	private static boolean checkThing(Actor o, FCheckPosition tm) {
		Actor a = tm.thing;
		if (o == a || o.bTHRUACTORS || a.bTHRUACTORS || sharesThruBits(o, a)) return true;
		if (!o.bSOLID && !o.bSPECIAL && !o.bSHOOTABLE && !o.bTOUCHY) return true;
		double dist = o.radius + a.radius, x = tm.pos.x(), y = tm.pos.y(), z = a.pos.z();
		if (Math.abs(o.pos.x() - x) >= dist || Math.abs(o.pos.y() - y) >= dist) return true;
		if (a.bTHRUSPECIES && a.GetSpecies().equals(o.GetSpecies())) return true;
		a.blockingMobj = o;
		double top = o.top();
		boolean unblocking = false;
		if (!a.bFLOAT && !a.bMISSILE && !a.bSKULLFLY && !a.bNOGRAVITY && o.bSOLID && o.bACTLIKEBRIDGE && a.bISMONSTER && top >= tm.floorz && top <= z + a.maxStepHeight) {
			tm.stepthing = o;
			tm.floorz = top;
		}
		// Players that got stuck in something may always walk out of it.
		if ((tm.fromPMove || a.player != null) && o.bSOLID) {
			if (x == a.pos.x() && y == a.pos.y()) unblocking = true;
			else if (Math.abs(o.pos.x() - a.pos.x()) < dist && Math.abs(o.pos.y() - a.pos.y()) < dist && Math.hypot(o.pos.x() - x, o.pos.y() - y) > a.Distance2D(o))
				unblocking = a.top() > o.pos.z() && z < top || a.bDONTOVERLAP && o.bDONTOVERLAP;
		}
		if ((a.bCANPASS || o.bACTLIKEBRIDGE) && (!a.bMISSILE || !a.bRIPPER || o.bDONTRIP || a.bNOBOSSRIP && o.bBOSS)) {
			if (o.bSPECIAL) {
				if (z > top || a.top() < o.pos.z()) return true;
			} else if (a.bDONTOVERLAP && o.bDONTOVERLAP) return unblocking;
			else if (z >= top || a.top() <= o.pos.z()) return true;
		}
		if ((o.bSOLID || o.bTOUCHY || o.bBUMPSPECIAL) && (a.bSOLID || a.bMISSILE || a.bBLASTED || a.bBLOCKEDBYSOLIDACTORS || a.bMBFBOUNCER) && !canCollide(a, o)) return true;
		if (o.bTOUCHY && a.bSOLID && o.health > 0 && (o.bARMED || o.sentient()) && (o.player != null || o.zclass != a.zclass) && (!o.bDONTHARMSPECIES || !o.GetSpecies().equals(a.GetSpecies()))
			&& top >= z && a.top() >= o.pos.z() && o.master != a && a.master != o) {
			o.bARMED = false;
			Combat.damage(o, null, null, o.health, "none", Combat.FORCED, 0);
			return true;
		}
		bump(o, a);
		if (a.bSKULLFLY) {
			boolean r = a.Slam(o);
			a.blockingMobj = null;
			return r;
		}
		if (a.bBLASTED && o.bSHOOTABLE && !o.bBOSS && o.bISMONSTER && !o.bDONTBLAST) {
			o.vel = o.vel.plus(a.vel.x(), a.vel.y(), 0);
			if (Math.abs(o.vel.x()) + Math.abs(o.vel.y()) > 3) {
				int d = a.mass / 100 + 1, dealt = Combat.damage(o, a, a, d, a.damageType, 0, 0);
				Combat.traceBleed(dealt > 0 ? dealt : d, o, a);
				d = o.mass / 100 + 1;
				dealt = Combat.damage(a, o, o, d >> 2, a.damageType, 0, 0);
				Combat.traceBleed(dealt > 0 ? dealt : d, a, o);
			}
			return false;
		}
		if (a.bMISSILE || a.bMBFBOUNCER && !a.bSOLID) return missileHit(o, tm, z);
		if (o.bPUSHABLE && !a.bCANNOTPUSH && o.lastpush != tm.pushTime) {
			Combat.pushSound(o);
			o.vel = o.vel.plus(a.vel.x() * o.pushfactor, a.vel.y() * o.pushfactor, 0);
			o.lastpush = tm.pushTime;
		}
		boolean solid = o.bSOLID && !o.bNOCLIP && (a.bSOLID || a.bBLOCKEDBYSOLIDACTORS);
		if (o.bSPECIAL && a.bPICKUP && o.pos.z() < a.top() - a.maxStepHeight) Combat.touch(o, a);
		return !solid || unblocking;
	}

	/** Runs the special of a thing that acts when something bumps into it. */
	private static void bump(Actor o, Actor a) {
		if (!o.bBUMPSPECIAL || o.level.maptime <= o.lastbump) return;
		// 8 = monsters too, 16 = missiles too (THINGSPEC_MonsterTrigger, THINGSPEC_MissileTrigger).
		if ((a.player != null || (o.activationtype & 8) != 0 && a.bISMONSTER || (o.activationtype & 16) != 0 && a.bMISSILE) && Specials.activateThing(o, a, false)) o.lastbump = o.level.maptime + 35;
	}

	private static boolean missileHit(Actor o, FCheckPosition tm, double z) {
		Actor a = tm.thing;
		if (o.bNONSHOOTABLE || o.bGHOST && a.bTHRUGHOST) return true;
		if (a.bMTHRUSPECIES && a.target != null && a.target.GetSpecies().equals(o.GetSpecies())) return true;
		if (o.bCORPSE && a.bRIPPER && !o.bSHOOTABLE) return true;
		if (z > o.pos.z() + (o.projectilepassheight > 0 ? o.projectilepassheight : o.height) || a.top() < o.pos.z()) return true;
		if (a.bBOUNCEONACTORS && (a.IsZeroDamage() || !a.bMISSILE)) return (a.target == o && !a.bHITOWNER || !o.bSOLID) && a.SpecialMissileHit(o) != 0;
		int r = a.SpecialMissileHit(o);
		if (r == 0 || r == 1) return r == 1;
		if (a.target != null) {
			if (o == a.target && !a.bHITOWNER) return true;
			if (!Combat.canHurt(o, a.target)) return false;
		}
		if (!o.bSHOOTABLE) return !o.bSOLID;
		if (o.bSPECTRAL && !a.bSPECTRAL) return true;
		if (tm.doRipping && !o.bDONTRIP && Combat.ripLevel(o, a) && (!a.bNOBOSSRIP || !o.bBOSS)) {
			if (tm.ripped.add(o)) {
				Combat.missileDamage(a, o);
				if (o.bPUSHABLE && !a.bCANNOTPUSH && o.lastpush != tm.pushTime) {
					o.vel = o.vel.plus(a.vel.x() * o.pushfactor, a.vel.y() * o.pushfactor, 0);
					o.lastpush = tm.pushTime;
				}
			}
			specials.clear();
			return true;
		}
		Combat.missileDamage(a, o);
		if (o.bTHRUREFLECT && o.bREFLECTIVE && a.bMISSILE) {
			if (a.bSEEKERMISSILE) a.tracer = a.target;
			a.target = o;
			return true;
		}
		return false;
	}

	/** Whether an actor has room where it stands. */
	static boolean fits(Actor a) {
		boolean pickup = a.bPICKUP;
		a.bPICKUP = false;
		boolean ok = checkPosition(a, a.pos.xy(), new FCheckPosition(), false);
		a.bPICKUP = pickup;
		return ok && a.pos.z() >= a.floorZ && a.top() <= a.ceilingZ;
	}

	/** The highest actor in the way at the current height, or null. */
	static Actor onActor(Actor a, boolean quick) {
		if (a.bNOCLIP || a.bTHRUACTORS) return null;
		Actor on = null;
		for (Actor o : a.level.blockmap.things(a.pos.x(), a.pos.y(), a.radius)) {
			if (o.bDestroyed || o == a || on != null && !quick && o.top() < on.top()) continue;
			if (o.bTHRUACTORS || sharesThruBits(o, a) || !o.bSOLID || o.bSPECIAL || o.bNOCLIP || o.bTOUCHY) continue;
			double dist = o.radius + a.radius;
			if (Math.abs(o.pos.x() - a.pos.x()) >= dist || Math.abs(o.pos.y() - a.pos.y()) >= dist) continue;
			if (a.bTHRUSPECIES && o.GetSpecies().equals(a.GetSpecies())) continue;
			if (o.bCORPSE && !a.bICECORPSE || !o.bACTLIKEBRIDGE && a.bSPECIAL) continue;
			if (a.pos.z() > o.top() || a.top() <= o.pos.z() || !canCollide(a, o)) continue;
			if (a.bMISSILE || a.bMBFBOUNCER && !a.bSOLID) {
				if (o.bNONSHOOTABLE || o.bGHOST && a.bTHRUGHOST || o.bSPECTRAL && !a.bSPECTRAL) continue;
				if (a.target != null && (a.bMTHRUSPECIES && a.target.GetSpecies().equals(o.GetSpecies()) || a.target == o && !a.bHITOWNER)) continue;
				if (o.bTHRUREFLECT && o.bREFLECTIVE && a.bMISSILE) continue;
				if (a.pos.z() > o.pos.z() + (o.projectilepassheight > 0 ? o.projectilepassheight : o.height)) continue;
				if (a.bRIPPER && !o.bDONTRIP && (!a.bNOBOSSRIP || !o.bBOSS) && Combat.ripLevel(o, a)) continue;
			}
			on = o;
			if (quick) break;
		}
		return on;
	}

	// ---- moving ----

	/** Things that act when pushed or hit. "window" is where to test whether the actor would have fitted through. */
	private static void push(Line l, int side, Actor a, Vec2 window) {
		if (l.special == 0 || a.bNOTRIGGER) return;
		if (window != null && l.back != null) {
			double x = window.x(), y = window.y(), z = a.pos.z(), t = a.top();
			Sector f = l.front.sector, b = l.back.sector;
			if (f.ceilingplane.z(x, y) >= t && b.ceilingplane.z(x, y) >= t && f.floorplane.z(x, y) <= z && b.floorplane.z(x, y) <= z) {
				boolean blocked = false;
				for (F3DFloor r : b.ffloors) if (r.solid() && r.bottom.z(x, y) < t && r.top.z(x, y) > z) blocked = true;
				if (!blocked) return;
			}
		}
		if (a.bCANPUSHWALLS) Specials.activate(l, a, side, Line.PUSH);
		else if (a.bACTIVATEIMPACT) Specials.activate(l, a.bMISSILE && a.target != null ? a.target : a, side, Line.IMPACT);
	}

	/** "dropoff": 0 = no, 1 = yes, 2 = only when the target is down there too. "onfloor" keeps the actor on a slope. */
	static boolean tryMove(Actor a, Vec2 pos, int dropoff, Plane onfloor, FCheckPosition tm, boolean missileCheck) {
		Sector oldsec = a.curSector;
		double oldz = a.pos.z();
		tm.floatok = tm.portalstep = false;
		if (onfloor != null) a.SetZ(onfloor.z(pos.x(), pos.y()));
		a.bINTRYMOVE = true;
		if (!checkPosition(a, pos, tm, false)) {
			Actor b = a.blockingMobj;
			if (b != null) collided(a, b);
			if (b == null || b.player != null || a.player == null || b.top() - a.pos.z() > a.maxStepHeight || b.curSector.ceilingplane.z(pos.x(), pos.y()) - b.top() < a.height || tm.ceilingz - b.top() < a.height)
				return pushed(a, oldz);
			if (!a.bCANPASS) return stop(a, oldz);
		}
		if (a.bFLOORHUGGER) a.SetZ(tm.floorz);
		else if (a.bCEILINGHUGGER) a.SetZ(tm.ceilingz - a.height);
		if (onfloor != null && tm.floorsector == a.floorsector) a.SetZ(tm.floorz);
		if (!a.bNOCLIP) {
			if (tm.ceilingz - tm.floorz < a.height) return pushed(a, oldz);
			tm.floatok = true;
			boolean flying = a.bFLY && a.bNOGRAVITY;
			if (!a.bTELEPORT && tm.ceilingz < a.top() && !a.bCEILINGHUGGER && !flying) return pushed(a, oldz);
			if (flying && a.top() > tm.ceilingz) return pushed(a, oldz);
			if (!a.bTELEPORT && (!a.bFLOORHUGGER || a.bNODROPOFF)) {
				if (a.bMISSILE && !a.bSTEPMISSILE && tm.floorz > a.pos.z() && !a.bFLOORHUGGER || tm.floorz - a.pos.z() > a.maxStepHeight) return pushed(a, oldz);
				if (a.pos.z() < tm.floorz) {
					// Stepping up must not end inside another actor.
					double z = a.pos.z();
					a.SetZ(tm.floorz);
					boolean good = onActor(a, true) == null;
					a.SetZ(z);
					if (!good) return pushed(a, oldz);
					if (a.bSTEPMISSILE) {
						a.SetZ(tm.floorz);
						if (a.vel.z() < 0) {
							if (a.bBOUNCEONFLOORS) {
								F3DFloor f = floorBelow(tm.cursector, tm.pos.x(), tm.pos.y(), tm.pos.z(), 0, a.maxStepHeight);
								Physics.bounceFloor(a, f != null ? f.top : tm.floorsector.floorplane, f != null);
							} else a.vel = a.vel.withZ(0);
						}
					}
				}
			}
			if (dropoff == 2 && (tm.floorz - tm.dropoffz > 128 || a.target == null || a.target.pos.z() > tm.dropoffz)) dropoff = 0;
			if (dropoff == 0 && !a.bDROPOFF && !a.bFLOAT && !a.bMISSILE || a.bNODROPOFF) {
				if (!a.bAVOIDINGDROPOFF) {
					double floor = a.bONMOBJ ? Math.max(a.pos.z(), tm.floorz) : tm.floorz;
					if (floor - tm.dropoffz > a.maxDropoffHeight && !a.bBLASTED && !missileCheck) return stop(a, oldz);
				} else if (a.floorZ - tm.floorz > a.maxDropoffHeight || a.dropoffZ - tm.dropoffz > a.maxDropoffHeight) return stop(a, a.pos.z());
			}
			if (a.bCANTLEAVEFLOORPIC && (!tm.floorpic.equalsIgnoreCase(a.floorpic) || tm.floorz != a.pos.z())) return stop(a, oldz);
		}
		if (a.bMBFBOUNCER && !a.bMISSILE && !a.bNOGRAVITY && !a.sentient() && tm.floorz - a.pos.z() > 16) return stop(a, a.pos.z());

		Hit cross = crossedPortal();
		if (cross != null) {
			Vec3 old = a.pos;
			Vec2 to = Portal.move(cross.line, tm.pos.xy()), from = Portal.move(cross.line, old.xy());
			double z = old.z() + Portal.rise(cross.line);
			a.pos = new Vec3(from.x(), from.y(), z);
			if (!checkPosition(a, to, new FCheckPosition(), true)) {
				if (a.blockingMobj != null) collided(a, a.blockingMobj);
				return stop(a, old);
			}
			a.unlink();
			a.pos = new Vec3(to.x(), to.y(), z);
			double turn = Portal.turn(cross.line);
			a.vel = a.vel.withXy(Actor.RotateVector(a.vel.xy(), turn));
			a.angle += turn;
			a.link();
			findFloorCeiling(a, 0);
			a.prev = a.pos;
		} else {
			a.unlink();
			a.floorZ = tm.floorz;
			a.ceilingZ = tm.ceilingz;
			a.dropoffZ = tm.dropoffz;
			a.floorpic = tm.floorpic;
			a.floorsector = tm.floorsector;
			a.ceilingpic = tm.ceilingpic;
			a.ceilingsector = tm.ceilingsector;
			a.pos = a.pos.withXy(pos);
			a.link();
		}
		if (!a.bTELEPORT && !a.bNOCLIP) for (Hit h; (h = specials.pollLast()) != null; ) {
			int side = h.line.sideOf(h.to.x(), h.to.y()), before = h.line.sideOf(h.from.x(), h.from.y());
			if (side == before || h.line.special == 0 || a.bNOTRIGGER) continue;
			Specials.activate(h.line, a, before, a.player != null ? Line.CROSS : a.bACTIVATEMCROSS ? Line.MONSTER_CROSS : a.bACTIVATEPCROSS ? Line.MISSILE_CROSS : Specials.ANY_CROSS);
		}
		if (oldsec != a.curSector) Specials.sectorChanged(a, oldsec);
		a.bINTRYMOVE = false;
		return true;
	}

	/** The nearest portal the way leads through from front to back. */
	private static Hit crossedPortal() {
		Hit best = null;
		double frac = 1.1;
		for (Hit h : portals) {
			if (!h.line.passable() || h.line.sideOf(h.from.x(), h.from.y()) != 0 || h.line.sideOf(h.to.x(), h.to.y()) != 1) continue;
			double f = intercept(h.from.x(), h.from.y(), h.to.x() - h.from.x(), h.to.y() - h.from.y(), h.line.v1.x, h.line.v1.y, h.line.dx, h.line.dy);
			if (f < frac) {
				frac = f;
				best = h;
			}
		}
		return best;
	}

	private static boolean stop(Actor a, double z) { return stop(a, a.pos.withZ(z)); }
	private static boolean stop(Actor a, Vec3 p) {
		a.pos = p;
		a.bINTRYMOVE = false;
		return false;
	}

	/** The move failed: lines on the way may still react to the push. */
	private static boolean pushed(Actor a, double oldz) {
		stop(a, oldz);
		if (a.bTELEPORT || a.bNOCLIP) return false;
		if (a.bBLASTED) Combat.damage(a, null, null, a.mass >> 5, "melee", 0, 0);
		List<Hit> l = new ArrayList<>(specials);
		for (int i = l.size() - 1; i >= 0; i--) push(l.get(i).line, l.get(i).line.sideOf(l.get(i).to.x(), l.get(i).to.y()), a, l.get(i).to);
		return false;
	}

	/** Fraction along the first line where the second one crosses it. */
	static double intercept(double x, double y, double dx, double dy, double ox, double oy, double odx, double ody) {
		double den = ody * dx - odx * dy;
		return den == 0 ? 0 : ((ox - x) * ody + (y - oy) * odx) / den;
	}

	// ---- sliding along walls ----

	private static final class Slide {
		final Actor a;
		double best;
		Line line;
		Vec2 move;
		Slide(Actor a) { this.a = a; }

		/** Finds the first wall that stops a corner of the box. */
		void trace(double x, double y, Vec2 way) {
			for (Traverse.Cross c : Traverse.lines(a.level, x, y, way.x(), way.y())) {
				Line l = c.line();
				if (!l.is(Line.TWO_SIDED) || l.back == null) {
					if (l.sideOf(a.pos.x(), a.pos.y()) == 1) continue;
				} else if (!blocks(l, a)) {
					double px = x + way.x() * c.frac(), py = y + way.y() * c.frac();
					Opening o = Opening.of(a, l, px, py, null);
					if (o.range >= a.height && o.top >= a.top() && o.bottom - a.pos.z() <= a.maxStepHeight) {
						if (a.pos.z() >= o.bottom) continue;
						double z = a.pos.z();
						a.SetZ(o.bottom);
						boolean good = onActor(a, true) == null;
						a.SetZ(z);
						if (good) continue;
					}
				}
				if (c.frac() < best) {
					best = c.frac();
					line = l;
				}
				return;
			}
		}

		/** Turns the rest of the movement along the wall. */
		void along(Line l) {
			boolean icy = !a.bNOFRICTIONBOUNCE && move.lengthSquared() > 16 && a.pos.z() <= a.floorZ && friction(a) > FRICTION;
			double x = move.x(), y = move.y();
			if (l.dx == 0 || l.dy == 0) {
				boolean vertical = l.dx == 0, bounce = icy && (vertical ? Math.abs(x) > Math.abs(y) : Math.abs(y) > Math.abs(x));
				if (bounce) grunt();
				move = vertical ? new Vec2(bounce ? -x / 2 : 0, bounce ? y / 2 : y) : new Vec2(bounce ? x / 2 : x, bounce ? -y / 2 : 0);
				return;
			}
			double wall = l.angle() + (l.sideOf(a.pos.x(), a.pos.y()) == 1 ? 180 : 0), dir = move.angle(), delta = Actor.turn(dir - wall);
			if (icy && delta > 45 && delta < 135) {
				grunt();
				move = Vec2.polar(Actor.turn(wall - delta), move.length() / 2);
				return;
			}
			double px = a.pos.x(), py = a.pos.y();
			double i1 = intercept(l.v1.x, l.v1.y, l.dx, l.dy, px, py, l.dy, -l.dx), i2 = intercept(l.v1.x, l.v1.y, l.dx, l.dy, px, py, x, y), i3 = intercept(px, py, x, y, l.v1.x, l.v1.y, l.dx, l.dy);
			move = i3 == 0 ? Vec2.ZERO : new Vec2((i2 - i1) * l.dx / i3, (i2 - i1) * l.dy / i3);
		}

		private void grunt() { if (a.player != null && a.health > 0) Sounds.play(a, "*grunt", 2, 0, 1, Sounds.IDLE, 0, 0); }

		void run(Vec2 way, int steps) {
			if (a.player != null && a.player.mo == a && a.reactionTime > 0) return;
			for (int tries = 2; tries > 0; tries--) {
				double r = a.radius, x = a.pos.x(), y = a.pos.y(), lx = way.x() > 0 ? x + r : x - r, tx = way.x() > 0 ? x - r : x + r, ly = way.y() > 0 ? y + r : y - r, ty = way.y() > 0 ? y - r : y + r;
				best = 1.01;
				trace(lx, ly, way);
				trace(tx, ly, way);
				trace(lx, ty, way);
				if (best > 1) break;
				best -= 1 / 32.0;
				if (best > 0) {
					Vec2 v = a.vel.xy();
					if (!step(a, way.times(best), false)) break;
					if (!a.vel.xy().equals(v)) return;
				}
				best = Math.min(1, 1 - (best + 1 / 32.0));
				if (best <= 0) return;
				way = move = way.times(best);
				along(line);
				a.vel = a.vel.withXy(move.times(steps));
				PlayerInfo p = a.player;
				if (p != null && p.mo == a) p.vel = new Vec2(Math.abs(p.vel.x()) > Math.abs(a.vel.x()) ? a.vel.x() : p.vel.x(), Math.abs(p.vel.y()) > Math.abs(a.vel.y()) ? a.vel.y() : p.vel.y());
				Vec2[] m = {move};
				Plane walk = slopeWalk(a, m);
				move = m[0];
				// The next try starts from the unbent direction again.
				if (tryMove(a, a.pos.xy().plus(move), 1, walk, new FCheckPosition(), false)) return;
			}
			if (!step(a, new Vec2(0, way.y()), true)) step(a, new Vec2(way.x(), 0), true);
		}
	}

	private static boolean step(Actor a, Vec2 way, boolean slopes) {
		Vec2[] m = {way};
		Plane walk = slopes ? slopeWalk(a, m) : null;
		return tryMove(a, a.pos.xy().plus(m[0]), 1, walk, new FCheckPosition(), false);
	}

	static void slide(Actor a, Vec2 way, int steps) { new Slide(a).run(way, steps); }

	// ---- slopes and friction ----

	/** Bends a movement along the slope the actor stands on; "move" is changed. Returns the slope to follow, or null. */
	static Plane slopeWalk(Actor a, Vec2[] move) {
		if (a.bNOGRAVITY) return null;
		double x = a.pos.x(), y = a.pos.y(), z = a.pos.z();
		Plane p = a.floorsector.floorplane;
		double here = p.z(x, y);
		for (Sector s : a.floorsector == a.curSector ? List.of(a.floorsector) : List.of(a.floorsector, a.curSector)) for (F3DFloor f : s.ffloors) {
			if (!f.solid()) continue;
			double t = f.top.z(x, y);
			if (t > here && t <= z + a.maxStepHeight) {
				p = f.top.facingUp();
				here = t;
			}
		}
		if (a.floorsector != a.curSector && here > a.floorZ + 4 || z - here > 1 || !p.sloped()) return null;
		Plane result = a.floorsector == a.curSector ? p : null;
		Vec2 dest = a.pos.xy().plus(move[0]), n = new Vec2(p.a, p.b);
		double t = p.a * dest.x() + p.b * dest.y() + p.c * z + p.d;
		if (t < 0) {
			if (p.c < a.maxSlopeSteepness) {
				if (a.bNOCLIP) return result;
				boolean push = true;
				if (p.c > a.maxSlopeSteepness * 2 / 3) for (Sector s : a.touching) if (s.floorplane.c >= a.maxSlopeSteepness && s.floorplane.z(dest.x(), dest.y()) >= z - a.maxStepHeight) push = false;
				if (push) {
					move[0] = n.times(2);
					a.vel = a.vel.withXy(move[0]);
				}
				return result;
			}
			move[0] = move[0].minus(n.times(t));
			return result;
		}
		if (t > 0 && Math.abs(z - here) < EPSILON) {
			move[0] = move[0].plus(n.times(t));
			return result;
		}
		return null;
	}

	static double friction(Actor a) {
		double f = FRICTION;
		if (a.bFLY && a.bNOGRAVITY) f = FRICTION_FLY;
		else if (!a.bNOGRAVITY && a.waterLevel > 1 || a.waterLevel == 1 && a.pos.z() > a.floorZ + 6) {
			f = a.curSector.friction;
			for (F3DFloor r : a.curSector.ffloors) {
				if (!r.is(F3DFloor.EXISTS) || !r.is(F3DFloor.SWIMMABLE) || a.pos.z() > r.top.z(a.pos.x(), a.pos.y()) || a.pos.z() < r.bottom.z(a.pos.x(), a.pos.y())) continue;
				if (r.model.friction < f || f == FRICTION) f = r.model.friction;
			}
		} else if (!a.bNOCLIP && !a.bNOGRAVITY) for (Sector s : a.touching) {
			double x = a.pos.x(), y = a.pos.y();
			for (F3DFloor r : s.ffloors) {
				if (!r.is(F3DFloor.EXISTS)) continue;
				if (r.is(F3DFloor.SOLID) ? Math.abs(a.pos.z() - r.top.z(x, y)) >= EPSILON : !r.is(F3DFloor.SWIMMABLE) || a.pos.z() > r.top.z(x, y) || a.top() < r.bottom.z(x, y)) continue;
				if (r.model.friction < f || f == FRICTION) f = r.model.friction;
			}
			if (s.friction != FRICTION && (s.friction < f || f == FRICTION) && a.pos.z() <= s.floorplane.z(x, y)) f = s.friction;
		}
		return a.friction == 1 ? f : Math.clamp(f * a.friction, 0, 1);
	}
}
