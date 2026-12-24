package pinkvalley.core;

import pinkvalley.script.Rng;
import pinkvalley.script.Rt;
import pinkvalley.script.Scripts;
import pinkvalley.script.State;
import pinkvalley.script.StateInfo;

/** Momentum: how velocity carries actors along. Ported from GZDoom's p_mobj.cpp. */
final class Physics {
	private Physics() {}

	private static final double MAX_MOVE = 30, STOP_SPEED = 0x1000 / 65536.0, CARRY_STOP = 0x1000 * 32 / 3 / 65536.0, CARRY = 3 / 32.0;
	private static int pushTime;


	/** Horizontal movement of one tic. Returns the floor height from before. */
	static double moveXY(Actor a, Vec2 scroll) {
		double oldFloor = a.floorZ;
		boolean slides = !scroll.equals(Vec2.ZERO);
		PlayerInfo p = a.player != null && a.player.mo == a ? a.player : null;
		boolean shortDuck = a.player != null && a.player.crouchfactor < 0.75;
		if ((a.waterLevel >= 1 || shortDuck) && !a.bNOFRICTION) {
			double max = a.waterLevel < 1 || a.bMISSILE || a.player != null && a.player.crouchoffset < -10 ? MAX_MOVE : MAX_MOVE / 4;
			double x = a.vel.x(), y = a.vel.y(), f = Math.min(x == 0 ? 1 : Math.clamp(x, -max, max) / x, y == 0 ? 1 : Math.clamp(y, -max, max) / y);
			a.vel = new Vec3(x * f, y * f, a.vel.z());
		}
		if (a.vel.lengthSquared() >= 5000.0 * 5000) a.vel = a.vel.unit().times(5000);
		Vec2 move = a.vel.xy();
		a.bSCROLLMOVE = false;
		if (Math.abs(scroll.x()) > CARRY_STOP) {
			scroll = scroll.withX(scroll.x() * CARRY);
			a.vel = a.vel.withX(a.vel.x() + scroll.x());
			a.bSCROLLMOVE = true;
		}
		if (Math.abs(scroll.y()) > CARRY_STOP) {
			scroll = scroll.withY(scroll.y() * CARRY);
			a.vel = a.vel.withY(a.vel.y() + scroll.y());
			a.bSCROLLMOVE = true;
		}
		move = move.plus(scroll);
		if (move.x() == 0 && move.y() == 0) {
			if (a.bSKULLFLY && !a.bNOAUTOOFFSKULLFLY) {
				a.bSKULLFLY = false;
				a.vel = Vec3.ZERO;
				if (!a.bDORMANT && a.seeState != null) a.SetState(a.seeState, false);
				else a.SetIdle(false);
				if (a.bDORMANT) a.tics = -1;
			}
			return oldFloor;
		}
		Vec2 startMove = move;
		Vec2[] m = {move};
		Plane walk = Move.slopeWalk(a, m);
		move = m[0];
		// Fast actors go in steps shorter than their own size.
		double max = a.radius - 1 <= 0 ? MAX_MOVE : a.radius - 1, fastest = Math.max(Math.abs(move.x()), Math.abs(move.y()));
		int steps = fastest > max ? (int) (1 + fastest / max) : 1, total = steps, step = 1;
		Vec2 one = startMove.times(1.0 / steps), start = a.pos.xy();
		FCheckPosition tm = new FCheckPosition();
		tm.doRipping = a.bRIPPER;
		tm.pushTime = ++pushTime;
		double oldAngle = a.angle;
		do {
			Vec2 to = start.plus(move.times((double) step / steps)), before = a.vel.xy();
			if (Move.tryMove(a, to, 1, walk, tm, false)) {
				if (a.pos.xy().equals(to)) continue;
				// Something moved or turned the actor meanwhile, for example a teleporter.
				if (a.vel.x() == 0 && a.vel.y() == 0) step = steps;
				else {
					double turned = Actor.turn(a.angle - oldAngle);
					if (turned != 0) {
						move = Actor.RotateVector(move, turned);
						oldAngle = a.angle;
					}
					start = a.pos.xy().minus(move.times((double) step / steps));
				}
				continue;
			}
			Actor hit = a.blockingMobj;
			Line wall = a.movementBlockingLine = a.blockingLine;
			if (wall == null && hit == null) {
				if (a.top() > tm.ceilingsector.ceilingplane.z(to.x(), to.y())) a.blockingCeiling = tm.ceilingsector;
				if (a.pos.z() < tm.floorsector.floorplane.z(to.x(), to.y())) a.blockingFloor = tm.floorsector;
			}
			if (!a.bMISSILE && a.bMBFBOUNCER && (hit != null ? bounceActor(a, hit, false) : bounceWall(a))) continue;
			if (a.bMISSILE) {
				missileStopped(a, tm);
				return oldFloor;
			}
			if (!a.bSLIDESONWALLS && !a.bBLASTED && !slides) {
				a.vel = new Vec3(0, 0, a.vel.z());
				break;
			}
			if (hit != null) {
				// Slide along the side of an actor.
				if (part(a, new Vec2(0, one.y()), tm)) a.vel = a.vel.withX(0);
				else if (part(a, new Vec2(one.x(), 0), tm)) a.vel = a.vel.withY(0);
				else a.vel = new Vec3(0, 0, a.vel.z());
				if (p != null) p.vel = new Vec2(a.vel.x() == 0 ? 0 : p.vel.x(), a.vel.y() == 0 ? 0 : p.vel.y());
				break;
			}
			if (wall != null && a.player != null && a.waterLevel > 0 && a.waterLevel < 3 && (a.player.cmd.forwardmove | a.player.cmd.sidemove) != 0 && wall.back != null && a.waterClimbSpeed != 0) a.vel = a.vel.withZ(a.waterClimbSpeed);
			if (!a.vel.xy().equals(before)) break;
			Move.slide(a, one, total);
			if (a.vel.x() == 0 && a.vel.y() == 0) break;
			move = a.vel.xy();
			one = move.times(1.0 / steps);
			m[0] = move;
			Move.slopeWalk(a, m);
			move = m[0];
			start = a.pos.xy().minus(move.times((double) step / steps));
		} while (++step <= steps);

		if (a.bMISSILE || a.bSKULLFLY || a.bNOFRICTION) return oldFloor;
		if (a.pos.z() > a.floorZ && !a.bONMOBJ && !(a.bFLY && a.bNOGRAVITY) && a.waterLevel == 0) {
			double f = a.level.airfriction;
			if (a.player != null && f != 1) {
				a.vel = new Vec3(a.vel.x() * f, a.vel.y() * f, a.vel.z());
				if (p != null) p.vel = p.vel.times(f);
			}
			return oldFloor;
		}
		double vx = Math.abs(a.vel.x()), vy = Math.abs(a.vel.y());
		if ((a.bCORPSE || a.bMBFBOUNCER && a.pos.z() > a.dropoffZ || a.bFALLING) && (vx > 0.25 || vy > 0.25) && a.floorZ > a.curSector.floorplane.z(a.pos.x(), a.pos.y()) && a.dropoffZ != a.floorZ) {
			// Bodies hanging over an edge keep sliding until they fall.
			boolean on3d = false;
			for (F3DFloor f : a.curSector.ffloors) on3d |= f.solid() && f.top.z(a.pos.x(), a.pos.y()) == a.floorZ;
			if (!on3d) return oldFloor;
		}
		if (vx < STOP_SPEED && vy < STOP_SPEED && (p == null || (p.cmd.forwardmove | p.cmd.sidemove) == 0)) {
			if (p != null) {
				a.PlayIdle();
				p.vel = Vec2.ZERO;
			}
			a.vel = new Vec3(0, 0, a.vel.z());
			a.bSCROLLMOVE = false;
		} else {
			double f = Move.friction(a);
			a.vel = new Vec3(small(a.vel.x() * f), small(a.vel.y() * f), a.vel.z());
			if (p != null) p.vel = new Vec2(small(p.vel.x() * Move.FRICTION), small(p.vel.y() * Move.FRICTION));
		}
		return oldFloor;
	}

	private static double small(double v) { return Math.abs(v) < Move.EPSILON ? 0 : v; }

	private static boolean part(Actor a, Vec2 way, FCheckPosition tm) {
		Vec2[] m = {way};
		Plane walk = Move.slopeWalk(a, m);
		return Move.tryMove(a, a.pos.xy().plus(m[0]), 1, walk, tm, false);
	}

	// ---- missiles and bouncing ----

	private static void missileStopped(Actor a, FCheckPosition tm) {
		Actor hit = a.blockingMobj;
		if (hit != null) {
			if (a.bALLOWBOUNCEONACTORS) {
				if (!bounceActor(a, hit, false)) Combat.explode(a, null, hit, false, "none");
				return;
			}
			if (Combat.reflect(a, hit)) return;
		} else if (bounceWall(a)) {
			bounceSound(a, false, 1);
			return;
		}
		Line c = tm.ceilingline;
		boolean sky = c != null && skyWall(c, a);
		if (sky && !a.bSKYEXPLODE) a.Destroy();
		else Combat.explode(a, a.blockingLine, hit, sky, "none");
	}

	/** Whether something flies above a wall where only the sky is. */
	private static boolean skyWall(Line l, Actor a) {
		return l.back != null && l.back.sector.surface[Sector.CEILING].texture.equalsIgnoreCase(Globals.skyflatnum) && a.pos.z() >= l.back.sector.ceilingplane.z(a.pos.x(), a.pos.y());
	}

	static void bounceSound(Actor a, boolean floor, double volume) {
		if (!floor && a.bNOWALLBOUNCESND || a.bNOBOUNCESOUND) return;
		Sounds.play(a, floor || a.wallBounceSound.isEmpty() ? a.bounceSound : a.wallBounceSound, Sounds.VOICE, 0, Math.clamp(volume, 0, 1), Sounds.IDLE, 0, 0);
	}

	/** True when that was the last bounce. */
	private static boolean spent(Actor a, Line l, Actor hit) {
		if (a.bouncecount <= 0 || --a.bouncecount != 0) return false;
		if (a.bMISSILE) Combat.explode(a, l, hit, false, "none");
		else a.Die(hit, null, 0, "none");
		return true;
	}

	private static void bounceState(Actor a, String... names) {
		if (!a.bUSEBOUNCESTATE) return;
		State s = a.FindState("bounce." + String.join(".", names), false);
		if (s != null) a.SetState(s, false);
	}

	private static void bounceAutoOff(Actor a, boolean slow, boolean floor) {
		if (a.bMBFBOUNCER) {
			if (Math.abs(a.vel.z()) < a.mass * a.pull() / 64) a.vel = a.vel.withZ(0);
		} else if ((a.bBOUNCEAUTOOFF || a.bBOUNCEAUTOOFFFLOORONLY && floor) && !a.bNOGRAVITY && slow) {
			a.bBOUNCEONWALLS = a.bBOUNCEONFLOORS = a.bBOUNCEONCEILINGS = a.bALLOWBOUNCEONACTORS = a.bBOUNCEAUTOOFF = a.bBOUNCELIKEHERETIC = a.bBOUNCEONACTORS = a.bBOUNCEAUTOOFFFLOORONLY = false;
		}
	}

	/** Bounces off a plane. True means it does not fly on. "floor3d" planes point the other way round. */
	static boolean bounceFloor(Actor a, Plane p, boolean floor3d) {
		if (a.bMISSILE) {
			int r = a.SpecialBounceHit(null, null, p, floor3d);
			if (r >= 0) return r == 0;
		}
		Vec3 n = new Vec3(p.a, p.b, p.c).times(floor3d ? -1 : 1);
		boolean ceiling = n.z() < 0;
		if (ceiling ? !a.bBOUNCEONCEILINGS : !a.bBOUNCEONFLOORS) return true;
		if ((ceiling ? a.ceilingpic : a.floorpic).equalsIgnoreCase(Globals.skyflatnum) && a.bDONTBOUNCEONSKY) {
			a.Destroy();
			return true;
		}
		if (spent(a, null, null)) return true;
		a.vel = a.vel.minus(n.times(a.vel.dot(n) * 2));
		if (a.bBOUNCELIKEHERETIC || a.bMBFBOUNCER) {
			if (!a.bKEEPBOUNCEANGLE) a.angle = a.vel.xy().angle();
			if (!a.bMBFBOUNCER) {
				a.bINBOUNCE = true;
				a.SetState(a.FindState("death", false), false);
				a.bINBOUNCE = false;
				return false;
			}
			a.vel = a.vel.withZ(a.vel.z() * a.bouncefactor);
		} else {
			a.vel = a.vel.times(a.bouncefactor);
			if (!a.bKEEPBOUNCEANGLE) a.angle = a.vel.xy().angle();
		}
		if (a.bBOUNCEMODIFIESPITCH) a.pitch = -Math.toDegrees(Math.atan2(a.vel.z(), a.vel.xy().length()));
		bounceSound(a, true, 1);
		bounceState(a, ceiling ? "ceiling" : "floor");
		bounceAutoOff(a, ceiling || a.vel.dot(n) < 3, !ceiling);
		return false;
	}

	static boolean bounceActor(Actor a, Actor o, boolean ontop) {
		if (a.bMISSILE) {
			int r = a.SpecialMissileHit(o);
			if (r < 0) r = a.SpecialBounceHit(o, null, null, false);
			if (r >= 0) return r == 1;
		}
		if (o.bREFLECTIVE && o.bTHRUREFLECT) return true;
		if (!a.bBOUNCEONACTORS && !(a.bMISSILE && (!a.bRIPPER || o.bDONTRIP || a.bNOBOSSRIP && o.bBOSS) && o.bREFLECTIVE) && (o.player != null || o.bISMONSTER)) return false;
		if (a.bMISSILE && a.bRIPPER && o.bSHOOTABLE && !(a.bBOUNCEONUNRIPPABLES && o.bDONTRIP)) return true;
		if (o.bSHOOTABLE && a.bDONTBOUNCEONSHOOTABLES) a.bouncecount = 1;
		if (spent(a, null, o)) return true;
		if (a.bHITTARGET) a.target = o;
		if (a.bHITMASTER) a.master = o;
		if (a.bHITTRACER) a.tracer = o;
		if (!ontop) {
			double to = o.AngleTo(a, false) + Rng.get("bounce").next() % 16 - 8, speed = a.vel.xy().length() * a.wallbouncefactor;
			if (!a.bKEEPBOUNCEANGLE) a.angle = to;
			a.vel = a.vel.withXy(Vec2.polar(to, speed));
			bounceSound(a, true, 1);
		} else {
			a.vel = a.vel.withZ(-a.vel.z());
			if (a.bBOUNCELIKEHERETIC && !a.bMBFBOUNCER) {
				a.bINBOUNCE = true;
				a.SetState(a.FindState("death", false), false);
				a.bINBOUNCE = false;
				return false;
			}
			a.vel = a.bMBFBOUNCER ? a.vel.withZ(a.vel.z() * a.bouncefactor) : a.vel.times(a.bouncefactor);
			if (a.bBOUNCEMODIFIESPITCH) a.pitch = -Math.toDegrees(Math.atan2(a.vel.z(), a.vel.xy().length()));
			bounceSound(a, true, 1);
			bounceAutoOff(a, a.vel.z() < 3, a.vel.z() >= 0);
		}
		if (o.bSHOOTABLE && !o.bNOBLOOD) bounceState(a, "actor", "creature");
		else bounceState(a, "actor");
		return true;
	}

	static boolean bounceWall(Actor a) {
		if (!a.bBOUNCEONWALLS && !a.bBOUNCEONCEILINGS && !a.bBOUNCEONFLOORS) return false;
		double x = a.pos.x() + (a.vel.x() > 0 ? a.radius : -a.radius), y = a.pos.y() + (a.vel.y() > 0 ? a.radius : -a.radius);
		Line line = null;
		for (Traverse.Cross c : Traverse.lines(a.level, x, y, a.vel.x(), a.vel.y())) {
			Line l = c.line();
			if (!l.is(Line.BLOCK_EVERYTHING)) {
				if (!l.is(Line.TWO_SIDED) || l.back == null) {
					if (l.sideOf(a.pos.x(), a.pos.y()) == 1) continue;
				} else {
					Opening o = Opening.of(a, l, x + a.vel.x() * c.frac(), y + a.vel.y() * c.frac(), null);
					if (o.range >= a.height && o.top >= a.top() && o.bottom <= a.pos.z()) continue;
				}
			}
			line = l;
			break;
		}
		if (line == null) {
			line = a.blockingLine;
			if (line == null) return !(a.pos.z() - a.floorZ <= a.ceilingZ - a.pos.z() ? offFloor(a) : offCeiling(a));
		}
		if (!a.bBOUNCEONWALLS) return false;
		if (a.bMISSILE) {
			int r = a.SpecialBounceHit(null, line, null, false);
			if (r >= 0) return r == 1;
		}
		if (a.bDONTBOUNCEONSKY && skyWall(line, a)) {
			a.Destroy();
			return true;
		}
		if (spent(a, line, null)) return true;
		double to = (line.angle() + (line.sideOf(a.pos.x(), a.pos.y()) == 1 ? 180 : 0)) * 2 - a.vel.xy().angle(), speed = a.vel.xy().length() * a.wallbouncefactor;
		if (!a.bKEEPBOUNCEANGLE) a.angle = to;
		if (line.sideOfBox(a.pos.x(), a.pos.y(), a.radius) == -1) a.SetOrigin(a.pos.withXy(a.pos.xy().plus(Vec2.polar(to, a.radius))), true);
		a.vel = a.vel.withXy(Vec2.polar(to, speed < 1 ? 2 : speed));
		bounceState(a, "wall");
		return true;
	}

	private static boolean offFloor(Actor a) {
		F3DFloor f = Move.floorBelow(a.curSector, a.pos.x(), a.pos.y(), a.pos.z(), 0, a.maxStepHeight);
		return bounceFloor(a, f != null ? f.top : a.floorsector.floorplane, f != null);
	}

	private static boolean offCeiling(Actor a) {
		F3DFloor f = Move.ceilingAbove(a.curSector, a.pos.x(), a.pos.y(), a.pos.z(), a.top());
		return bounceFloor(a, f != null ? f.bottom : a.ceilingsector.ceilingplane, f != null);
	}

	// ---- up and down ----

	static double viewDelta(PlayerInfo p) { return (p.mo.viewHeight + p.crouchviewdelta - p.viewheight) / 8; }

	private static void hover(Actor a) {
		if (!a.bFLOAT || a.bDORMANT || a.target == null || a.bSKULLFLY || a.bINFLOAT) return;
		double dist = a.Distance2D(a.target), dz = a.target.center() - a.pos.z();
		if (dz < 0 && dist < -dz * 3) a.AddZ(-a.floatSpeed, true);
		else if (dz > 0 && dist < dz * 3) a.AddZ(a.floatSpeed, true);
	}

	/** Somebody the actor would stand on or bump into after its vertical move. */
	private static Actor onto(Actor a) {
		double z = a.pos.z();
		a.AddZ(a.vel.z(), true);
		hover(a);
		if (a.pos.z() <= a.floorZ) a.SetZ(a.floorZ);
		if (a.top() > a.ceilingZ) a.SetZ(a.ceilingZ - a.height);
		Actor on = Move.onActor(a, false);
		if (on != null && on != a.blockingMobj) Move.collided(a, on);
		a.SetZ(z);
		return on;
	}

	static void fall(Actor a, double pull, double oldFloor) {
		double start = a.vel.z(), v = start;
		if (a.pos.z() <= a.floorZ || a.bNOGRAVITY) return;
		if (a.waterLevel == 0 || a.player != null && (a.player.cmd.forwardmove | a.player.cmd.sidemove) == 0)
			// Walking off an edge starts with twice the pull.
			v -= v == 0 && oldFloor > a.floorZ && a.pos.z() == oldFloor ? pull * 2 : pull;
		if (a.player == null) {
			if (a.waterLevel >= 1) {
				double sink = a.bSPECIAL && !a.bISMONSTER ? a.bDROPPED ? -0.5 / 8 : 0 : -0.5 * Math.clamp(a.mass, 1, 4000) / 100;
				if (v < sink) v = Math.min(sink, v - Math.max(sink * 2, -8));
				else if (v > sink) v = Math.max(sink, start + Math.max(sink / 3, -8));
			}
		} else if (a.waterLevel > 1) v = v < -0.5 ? Math.min(start, -0.5) : start + (v - start) * 0.125;
		a.vel = a.vel.withZ(v);
	}

	private static void landed(Actor a, Actor on) {
		// Falling never hurts, no level of the PK3 turns that on.
		a.PlayerSquatView(on);
		a.PlayerLandedMakeGruntSound(on);
	}

	private static boolean hitsSky(Actor a, String texture) {
		if (!texture.equalsIgnoreCase(Globals.skyflatnum)) return false;
		if (!a.bSKYEXPLODE) a.Destroy();
		return true;
	}

	private static void moveZ(Actor a, double oldFloor) {
		PlayerInfo p = a.player;
		if (p != null && p.mo == a && a.pos.z() < a.floorZ) {
			p.viewheight -= a.floorZ - a.pos.z();
			p.deltaviewheight = viewDelta(p);
		}
		double pull = a.pull();
		a.AddZ(a.vel.z(), true);
		a.FallAndSink(pull, oldFloor);
		hover(a);
		if (p != null && a.bNOGRAVITY && a.pos.z() > a.floorZ && !a.bNOFRICTION) a.vel = a.vel.withZ(a.vel.z() * Move.FRICTION_FLY);
		if (a.waterLevel != 0 && !a.bNOGRAVITY && !a.bNOFRICTION) {
			double f = a.curSector.friction;
			for (F3DFloor r : a.curSector.ffloors) if (r.is(F3DFloor.EXISTS) && r.is(F3DFloor.SWIMMABLE) && a.pos.z() < r.top.z(a.pos.x(), a.pos.y()) && a.center() >= r.bottom.z(a.pos.x(), a.pos.y())) {
				f = r.model.friction;
				break;
			}
			a.vel = a.vel.withZ(a.vel.z() * f);
		}
		if (a.pos.z() <= a.floorZ) {
			a.blockingFloor = a.curSector;
			if (a.bMISSILE && !a.bNOCLIP) {
				a.SetZ(a.floorZ);
				if (a.bBOUNCEONFLOORS) offFloor(a);
				else if (a.bNOEXPLODEFLOOR) a.vel = a.vel.withZ(0);
				else if (!a.bFLOORHUGGER || a.bNODROPOFF) {
					boolean sky = hitsSky(a, a.floorpic);
					if (!a.bDestroyed) Combat.explode(a, null, null, sky, "none");
				}
				return;
			}
			if (a.bMBFBOUNCER && a.vel.z() != 0) offFloor(a);
			if (a.bDestroyed) return;
			a.SetZ(a.floorZ);
			if (a.vel.z() < 0) {
				if (a.damageType.equals("ice") && a.vel.z() < a.landingSpeed) {
					a.tics = 1;
					a.vel = Vec3.ZERO;
					return;
				}
				if (a.bSMASHABLE) {
					Combat.damage(a, null, null, a.health, "smash", 0, 0);
					if (a.bDestroyed) return;
				}
				if (p != null) {
					if (p.jumpTics < 0 || a.vel.z() < a.landingSpeed) p.jumpTics = 7;
					if (a.vel.z() < a.landingSpeed && !a.bNOGRAVITY) landed(a, null);
				}
				a.vel = a.vel.withZ(0);
			}
			if (a.bSKULLFLY) a.vel = a.vel.withZ(-a.vel.z());
			crash(a);
		}
		if (a.bDestroyed || a.top() <= a.ceilingZ) return;
		a.blockingCeiling = a.curSector;
		a.SetZ(a.ceilingZ - a.height);
		if (a.bBOUNCEONCEILINGS) {
			offCeiling(a);
			return;
		}
		if (a.bSKULLFLY) a.vel = a.vel.withZ(-a.vel.z());
		if (a.vel.z() > 0) a.vel = a.vel.withZ(0);
		if (a.bMISSILE && !a.bNOCLIP && !a.bCEILINGHUGGER) {
			boolean sky = hitsSky(a, a.ceilingpic);
			if (!a.bDestroyed) Combat.explode(a, null, null, sky, "none");
		}
	}

	/** A body reaches the ground. */
	static void crash(Actor a) {
		if (a.bDONTCORPSE || !a.bCORPSE && !a.bKILLED || a.bCRASHED || a.bICECORPSE) return;
		boolean gib = a.health < a.GetGibHealth();
		State s = null;
		if (!a.damageType.equals("none")) {
			if (gib) s = a.FindState("crash.extreme." + a.damageType, true);
			if (s == null) s = a.FindState("crash." + a.damageType, true);
		}
		if (s == null) s = a.FindState(gib ? "crash.extreme" : "crash", false);
		if (s != null) a.SetState(s, false);
		a.bCRASHED = true;
	}

	static void water(Actor a) {
		int old = a.waterLevel;
		double depth = 0, x = a.pos.x(), y = a.pos.y();
		if (a.curSector.water) depth = a.height;
		else for (F3DFloor r : a.curSector.ffloors) {
			if (!r.is(F3DFloor.EXISTS) || r.is(F3DFloor.SOLID) || !r.is(F3DFloor.SWIMMABLE)) continue;
			double top = r.top.z(x, y);
			if (top <= a.pos.z() || r.bottom.z(x, y) > a.center()) continue;
			depth = top - a.pos.z();
			break;
		}
		a.waterDepth = depth;
		a.waterLevel = depth > a.height / 2 ? a.player != null && depth >= a.player.viewheight || depth >= a.height ? 3 : 2 : depth > 0 ? 1 : 0;
		if (a.player != null) a.PlayDiveOrSurfaceSounds(old);
	}

	// ---- one tic of an actor ----

	private static void smoke(Actor a) {
		if (!a.bROCKETTRAIL && !a.bGRENADETRAIL || ++a.smokecounter < (a.bROCKETTRAIL ? 4 : 8)) return;
		a.smokecounter = 0;
		Rng r = Rng.get("rockettrail");
		Vec3 at;
		if (a.bROCKETTRAIL) at = a.pos.minus(a.vel);
		else {
			double dir = a.vel.xy().angle(), x = -Rt.cos(dir) * a.radius * 2 + r.next() / 64.0, y = -Rt.sin(dir) * a.radius * 2 + r.next() / 64.0;
			at = a.pos.plus(x, y, -a.height * a.vel.z() / 8 + a.height * (2 / 3.0));
		}
		Actor s = Actor.Spawn(Scripts.current.get(a.bROCKETTRAIL ? "rocketsmoketrail" : "grenadesmoketrail"), at, 1);
		if (s == null) return;
		s.tics = Math.max(1, s.tics - (r.next() & 3));
		// With the default settings only grenades and rockets of the simple kind leave visible smoke.
		s.bINVISIBLE = ((Integer) CVars.get("cl_rockettrails") & 2) == 0;
	}

	private static void fade(Actor a) {
		if (a.bVISIBILITYPULSE) {
			a.alpha += a.visdir > 0 ? 1 / 32.0 : -1 / 32.0;
			if (a.visdir > 0 && a.alpha >= 1) {
				a.alpha = 1;
				a.visdir = -1;
			} else if (a.visdir <= 0 && a.alpha <= 0.25) {
				a.alpha = 0.25;
				a.visdir = 1;
			}
		} else if (a.bSTEALTH && a.visdir != 0) {
			a.alpha += a.visdir > 0 ? 2.0 / 35 : -1.5 / 35;
			if (a.visdir > 0 ? a.alpha > 1 : a.alpha < a.stealthAlpha) {
				a.alpha = a.visdir > 0 ? 1 : a.stealthAlpha;
				a.visdir = 0;
			}
		}
	}

	private static final int[][] SCROLL = {{0, 1}, {0, 2}, {0, 4}, {-1, 0}, {-2, 0}, {-4, 0}, {0, -1}, {0, -2}, {0, -4}, {1, 0}, {2, 0}, {4, 0}, {1, 1}, {2, 2}, {4, 4}, {-1, 1}, {-2, 2}, {-4, 4}, {-1, -1}, {-2, -2}, {-4, -4}, {1, -1}, {2, -2}, {4, -4}};
	/** Scroll_North_Slow, the first sector special that carries the player. */
	private static final int SCROLL_NORTH_SLOW = 201;

	/** Movement of the floors an actor stands on. */
	private static Vec2 carried(Actor a) {
		if (a.bNOCLIP || a.bNOSECTOR || a.bNOGRAVITY) return Vec2.ZERO;
		double x = 0, y = 0;
		int nx = 0, ny = 0;
		for (Sector s : a.touching) {
			double sx = s.scrollX, sy = s.scrollY;
			int k = s.special - SCROLL_NORTH_SLOW;
			if (a.player != null && k >= 0 && k < SCROLL.length) {
				sx -= SCROLL[k][0] * 0.5;
				sy += SCROLL[k][1] * 0.5;
			}
			if (sx == 0 && sy == 0 || a.pos.z() > s.floorplane.z(a.pos.x(), a.pos.y())) continue;
			x += sx;
			y += sy;
			if (sx != 0) nx++;
			if (sy != 0) ny++;
		}
		return nx + ny == 0 ? Vec2.ZERO : new Vec2(nx > 1 ? x / nx : x, ny > 1 ? y / ny : y);
	}

	/** Slopes that are too steep push everything down. */
	private static void slope(Actor a) {
		if (!a.bSOLID || a.bNOCLIP || a.bNOGRAVITY || a.bNOBLOCKMAP || a.vel.z() > 0 || a.floorZ != a.pos.z()) return;
		double x = a.pos.x(), y = a.pos.y();
		Plane p = a.floorsector.floorplane;
		for (F3DFloor f : a.floorsector.ffloors) if (f.solid() && f.top.z(x, y) == a.floorZ) p = f.top.facingUp();
		if (p.c >= a.maxSlopeSteepness || p.z(x, y) > a.floorZ) return;
		if (p.c > a.maxSlopeSteepness * 2 / 3) for (Sector s : a.touching) if (s.floorplane.c >= a.maxSlopeSteepness && p.z(x, y) >= a.pos.z() - a.maxStepHeight) return;
		a.vel = a.vel.plus(p.a, p.b, 0);
	}

	static void tick(Actor a) {
		if (a.freezetics > 0) {
			a.freezetics--;
			return;
		}
		if (a.curState == null) {
			a.Destroy();
			return;
		}
		if (a.bNOINTERACTION) {
			if (a.IsFrozen()) return;
			if (!a.vel.equals(Vec3.ZERO) || !a.bNOBLOCKMAP) {
				a.unlink();
				a.bNOBLOCKMAP = true;
				a.pos = a.pos.plus(a.vel);
				a.link();
			}
		} else if (!move(a)) return;
		if (a.bHANDLENODELAY && !a.bDORMANT) {
			a.bHANDLENODELAY = false;
			if (a.curState.noDelay) {
				Object r = a.curState.run(a, a, new StateInfo(a.curState, StateInfo.ACTOR, 0));
				if (a.bDestroyed) return;
				if (r instanceof Object[] m) r = m[0];
				if (r instanceof State s && !a.SetState(s, false)) return;
			}
		}
		if ((a.curSector.flags & Sector.KILL_MONSTERS) != 0 && a.pos.z() == a.floorZ && a.player == null && a.bSHOOTABLE && !a.bFLOAT) {
			Combat.damage(a, null, null, Combat.TELEFRAG, "instantdeath", 0, 0);
			if (a.bDestroyed) return;
		}
		harm(a);
		if (a.bDestroyed || a.tics == -1 || --a.tics > 0) return;
		a.SetState(a.curState.nextState, false);
	}

	/** Everything about the place of an actor. False when nothing else may happen this tic. */
	private static boolean move(Actor a) {
		for (Actor i = a.inv, next; i != null; i = next) {
			next = i.inv;
			i.DoEffect();
		}
		if (a.bUNMORPHED || a.bDestroyed || a.IsFrozen()) return false;
		smoke(a);
		if (a.bVFRICTION && a.health > 0) {
			if (Math.abs(a.vel.z()) < 0.25) {
				a.vel = a.vel.withZ(0);
				a.bVFRICTION = false;
			} else a.vel = a.vel.withZ(a.vel.z() * Move.FRICTION);
		}
		fade(a);
		Vec2 scroll = carried(a);
		slope(a);
		if (a.bMISSILE && a.vel.x() == 0 && a.vel.y() == 0 && !a.IsZeroDamage()) a.VelFromAngle(Move.EPSILON, a.angle);
		a.blockingMobj = null;
		a.movementBlockingLine = null;
		a.blocking3DFloor = a.blockingFloor = a.blockingCeiling = null;
		double oldFloor = moveXY(a, scroll);
		if (a.bDestroyed) return false;
		if (a.vel.x() == 0 && a.vel.y() == 0) a.bBLASTED = false;
		if (a.vel.z() != 0 || a.blockingMobj != null || a.pos.z() != a.floorZ) {
			Actor on = a.bCANPASS || a.bSPECIAL ? onto(a) : null;
			if (on == null) {
				moveZ(a, oldFloor);
				a.bONMOBJ = false;
			} else {
				PlayerInfo p = a.player;
				if (p != null && a.vel.z() < a.level.gravity * a.curSector.gravity * -0.01 && !a.bNOGRAVITY) landed(a, on);
				if (on.top() - a.pos.z() <= a.maxStepHeight) {
					if (p != null && p.mo == a) {
						p.viewheight -= on.top() - a.pos.z();
						p.deltaviewheight = Math.max(p.deltaviewheight, viewDelta(p));
					}
					a.SetZ(on.top());
				}
				if (on.bBUMPSPECIAL && (p != null || (on.activationtype & 8) != 0 && a.bISMONSTER || (on.activationtype & 16) != 0 && a.bMISSILE) && a.level.maptime > on.lastbump && Specials.activateThing(on, a, false)) on.lastbump = a.level.maptime + 35;
				if (a.vel.z() != 0 && a.bALLOWBOUNCEONACTORS) {
					if (a.bMISSILE) Combat.missileDamage(a, on);
					if (!bounceActor(a, on, true) && a.bMISSILE) Combat.explode(a, null, on, false, "none");
				} else {
					a.bONMOBJ = true;
					a.vel = a.vel.withZ(0);
					crash(a);
				}
			}
		} else crash(a);
		if (a.bDestroyed) return false;
		water(a);
		if (a.poisonDurationReceived != 0 && a.level.time % (a.poisonPeriodReceived != 0 ? a.poisonPeriodReceived : 35) == 0) {
			Combat.damage(a, null, a.poisoner, a.poisonDamageReceived, a.poisonDamageTypeReceived.equals("none") ? "poison" : a.poisonDamageTypeReceived, 0, 0);
			if (--a.poisonDurationReceived == 0) a.poisonDamageReceived = 0;
		}
		return !a.bDestroyed;
	}

	// ---- dangerous places ----

	private static boolean affected(Actor a, Sector s) {
		return a.bFORCESECTORDAMAGE || !a.bNOSECTORDAMAGE && (a.player != null && a.player.mo == a || (s.moreflags & Sector.HURT_MONSTERS) != 0);
	}

	private static void harm(Actor a) {
		double x = a.pos.x(), y = a.pos.y();
		for (F3DFloor r : a.curSector.ffloors) {
			if (!r.is(F3DFloor.EXISTS) || r.is(F3DFloor.FIX) || !affected(a, r.model)) continue;
			if (r.is(F3DFloor.SOLID) ? a.pos.z() != r.top.z(x, y) : r.is(F3DFloor.NODAMAGE) || a.pos.z() > r.top.z(x, y) || a.top() < r.bottom.z(x, y)) continue;
			harm(a, r.model, r);
			break;
		}
		if (!a.bDestroyed && affected(a, a.curSector)) harm(a, a.curSector, null);
	}

	private static void harm(Actor a, Sector s, F3DFloor r) {
		if ((s.moreflags & Sector.HARM_IN_AIR) == 0 && (r == null || r.is(F3DFloor.SOLID)) && a.waterLevel == 0 && a.pos.z() != (r == null ? s.floorplane : r.top).z(a.pos.x(), a.pos.y())) return;
		PlayerInfo p = a.player;
		if (s.damageinterval <= 0) s.damageinterval = 32;
		if (p != null && (s.flags & (Sector.EXIT1 | Sector.EXIT2)) != 0) {
			Combat.damage(a, null, null, Combat.TELEFRAG, "instantdeath", 0, 0);
			a.level.exit((s.flags & Sector.EXIT2) != 0, 0);
			return;
		}
		if (s.damageamount > 0) {
			int boots = 0;
			for (Actor i = a.inv; i != null; i = i.inv) if (i.zclass.isA("powerironfeet")) boots = Math.max(boots, i.mode.equals("full") ? 2 : i.mode.equals("normal") ? 1 : 0);
			if (p != null && (s.flags & Sector.END_GODMODE) != 0) p.cheats &= ~2;
			if (boots == 0 || boots < 2 && Rng.get("actorinspecialsector").next() < s.leakydamage) {
				if (p != null && (s.flags & Sector.HAZARD) != 0) {
					p.hazardcount += s.damageamount;
					p.hazardtype = s.damagetype;
					p.hazardinterval = s.damageinterval;
				} else if (a.level.time % s.damageinterval == 0) {
					if (p == null || (p.cheats & (1 << 1 | 1 << 25)) == 0) Combat.damage(a, null, null, s.damageamount, s.damagetype, 0, 0);
					if (p != null && (s.flags & Sector.END_LEVEL) != 0 && p.health <= 10) a.level.exit(false, 0);
				}
			}
		} else if (s.damageamount < 0 && a.level.time % s.damageinterval == 0) Combat.give(a, -s.damageamount, 100);
		if (p != null && (s.flags & Sector.SECRET) != 0) {
			s.flags = s.flags & ~Sector.SECRET | Sector.SECRET_FOUND;
			Players.secret(a, true, true);
		}
	}
}
