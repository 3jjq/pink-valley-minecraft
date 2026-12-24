package pinkvalley.core;

import java.util.List;
import java.util.function.Predicate;
import pinkvalley.script.Rng;
import pinkvalley.script.Rt;
import pinkvalley.script.State;
import pinkvalley.script.ZClass;

/** How enemies look, walk and decide to attack. Ported from GZDoom's p_enemy.cpp. Patrol points and hated tags are left out, no map uses them. */
final class Enemy {
	private Enemy() {}

	private static final int NOTARGET = 1 << 3, FRIGHTENING = 1 << 10, MELEE_WEAPON = 1 << 15;
	/** Options of A_Chase and A_LookEx. */
	private static final int FAST = 1, NO_ACTIVE = 2, RESURRECT = 8, DONT_MOVE = 16, NO_RANDOM_TURN = 32, NO_DIRECTION_TURN = 64, NO_POST_ATTACK_TURN = 128, STOP_IF_BLOCKED = 256, DONT_IDLE = 512, DONT_LOOK_ALL_AROUND = 1024;
	private static final int NO_SIGHT = 1, NO_SOUND = 2, NO_SEE_SOUND = 8, FULL_VOLUME = 16, NO_JUMP = 32;
	private static final int NONE = 8;
	private static final double D = 0.7071075439453125;
	private static final double[] X = {1, D, 0, -D, -1, -D, 0, D}, Y = {0, D, 1, D, 0, -D, -1, -D};
	private static final int[] OPPOSITE = {4, 5, 6, 7, 0, 1, 2, 3, NONE}, DIAGONAL = {3, 1, 5, 7};

	private static int random(String name) { return Rng.get(name).next(); }

	// ---- can it attack? ----

	static boolean inMelee(Actor a, double range) {
		Actor t = a.target;
		if (t == null || a.Distance2D(t) >= (range < 0 ? a.meleeRange : range) + t.radius || (a.curSector.flags & Sector.NO_ATTACK) != 0) return false;
		if (!a.bNOVERTICALMELEERANGE && (t.pos.z() > a.top() || t.top() < a.pos.z())) return false;
		return !a.IsFriend(t) && Sight.check(a, t, 0);
	}

	private static boolean wantsToShoot(Actor a) {
		Actor t = a.target;
		if ((a.curSector.flags & Sector.NO_ATTACK) != 0 || !Sight.check(a, t, Sight.SEE_PAST_BLOCK_EVERYTHING)) return false;
		if (a.bJUSTHIT) {
			a.bJUSTHIT = false;
			if (!a.bFRIENDLY) return true;
			if (t.health <= 0) return false;
			if (!a.IsFriend(t)) return true;
			return (t.player != null || !t.bJUSTHIT) && random("defect") > 128;
		}
		if (a.reactionTime != 0 || a.IsFriend(t) || a.bFRIENDLY && hitsFriend(a)) return false;
		double dist = a.Distance2D(t) - 64;
		if (a.meleeState == null) dist -= 128;
		if (a.maxtargetrange > 0 && dist > a.maxtargetrange || a.meleeState != null && dist < a.meleethreshold) return false;
		return random("checkmissilerange") >= Math.min((int) (dist * a.missileChanceMult), a.minMissileChance);
	}

	static boolean hitsFriend(Actor a) {
		if (!a.bFRIENDLY || a.target == null) return false;
		FTranslatedLineTarget f = new FTranslatedLineTarget();
		Attack.aim(a, a.AngleTo(a.target, false), a.Distance2D(a.target), f, 0, 1, null, null);
		return f.linetarget != null && f.linetarget != a.target && a.IsFriend(f.linetarget);
	}

	// ---- walking ----

	private static boolean canJump(Actor a) { return a.bCANJUMP || a.bMBFBOUNCER && a.sentient() && a.bFLOAT; }
	private static boolean flies(Actor a) { return a.bNOGRAVITY || canJump(a); }

	private static boolean walk(Actor a) {
		if (a.bBLASTED) return true;
		if (a.movedir >= NONE || a.movedir < 0) {
			a.movedir = NONE;
			return false;
		}
		if (!flies(a) && a.pos.z() > a.floorZ && !a.bONMOBJ) return false;
		int dropoff = a.bJUMPDOWN && a.target != null && !a.target.IsFriend(a) && a.Distance2D(a.target) < 144 && random("dropoff") < 235 ? 2 : 0;
		Vec2 move = new Vec2(a.speed * X[a.movedir], a.speed * Y[a.movedir]), start = a.pos.xy();
		// Fast walkers go in steps shorter than their own size.
		double max = a.radius - 1, far = Math.max(Math.abs(move.x()), Math.abs(move.y())), oldAngle = a.angle;
		int steps = max > 0 && far > max ? 1 + (int) (far / max) : 1;
		FCheckPosition tm = new FCheckPosition();
		tm.fromPMove = true;
		boolean ok = true;
		for (int i = 1; i <= steps && ok; i++) {
			Vec2 to = start.plus(move.times((double) i / steps));
			ok = Move.tryMove(a, to, dropoff, null, tm, false);
			if (!ok || steps == 1 || a.pos.xy().equals(to)) continue;
			double turned = Actor.turn(a.angle - oldAngle);
			if (turned != 0) {
				move = Actor.RotateVector(move, turned);
				oldAngle = a.angle;
			}
			start = a.pos.xy().minus(move.times((double) i / steps));
		}
		if (ok) {
			if (!flies(a) && !a.bONMOBJ) {
				double z = a.pos.z();
				if (z < a.floorZ) a.SetZ(a.floorZ);
				else if (z <= a.floorZ + a.maxStepHeight) {
					a.SetZ(a.floorZ);
					if (!a.bNOCLIP && Move.onActor(a, true) != null) a.SetZ(z);
				}
			}
			a.bINFLOAT = false;
			return true;
		}
		if ((canJump(a) || a.bFLOAT) && tm.floatok) {
			double z = a.pos.z();
			a.AddZ(z < tm.floorz ? a.floatSpeed : -a.floatSpeed, true);
			if (a.bNOCLIP || Move.onActor(a, true) == null) {
				a.bINFLOAT = true;
				return true;
			}
			a.SetZ(z);
		}
		List<Line> hit = Move.takeSpecials();
		if (hit.isEmpty()) return false;
		a.movedir = NONE;
		if (a.bNOTRIGGER) return false;
		int good = 0;
		for (Line l : hit) if (a.bCANUSEWALLS && Specials.activate(l, a, 0, Line.USE) || a.bCANPUSHWALLS && Specials.activate(l, a, 0, Line.PUSH)) good |= l == a.blockingLine ? 1 : 2;
		return good != 0 && random("opendoor") >= 203 ^ (good & 1) != 0;
	}

	private static boolean tryDir(Actor a, int dir) {
		a.movedir = dir;
		if (!walk(a)) return false;
		a.movecount = random("trywalk") & 15;
		return true;
	}

	private static void newDir(Actor a, double dx, double dy) {
		boolean[] tried = new boolean[9];
		int old = a.movedir < 0 ? NONE : a.movedir, back = OPPOSITE[old];
		int d0 = dx > 10 ? 0 : dx < -10 ? 4 : NONE, d1 = dy < -10 ? 6 : dy > 10 ? 2 : NONE;
		if (d0 != NONE && d1 != NONE) {
			a.movedir = DIAGONAL[(dy < 0 ? 2 : 0) + (dx > 0 ? 1 : 0)];
			if (a.movedir != back) {
				tried[a.movedir] = true;
				if (tryDir(a, a.movedir)) return;
			}
		}
		if (!a.bAVOIDINGDROPOFF) {
			if (random("newchasedir") > 200 || Math.abs(dy) > Math.abs(dx)) {
				int t = d0;
				d0 = d1;
				d1 = t;
			}
			if (d0 == back) d0 = NONE;
			if (d1 == back) d1 = NONE;
		}
		if (d0 != NONE && !tried[d0]) {
			tried[d0] = true;
			if (tryDir(a, d0)) return;
		}
		if (d1 != NONE && !tried[d1]) {
			tried[d1] = true;
			if (tryDir(a, d1)) return;
		}
		if (!a.bAVOIDINGDROPOFF && old != NONE && !tried[old]) {
			tried[old] = true;
			if (tryDir(a, old)) return;
		}
		boolean up = (random("newchasedir") & 1) != 0;
		for (int i = 0; i < 8; i++) {
			int d = up ? i : 7 - i;
			if (d == back || tried[d]) continue;
			tried[d] = true;
			if (tryDir(a, d)) return;
		}
		if (back != NONE && !tried[back] && tryDir(a, back)) return;
		a.movedir = NONE;
	}

	static void newChaseDir(Actor a) {
		a.strafecount = 0;
		Actor t = a.target;
		if (t == null) {
			randomDir(a);
			return;
		}
		Vec2 way = t.pos.xy().minus(a.pos.xy());
		if (!a.bNOFEAR && (t.player != null && (t.player.cheats & FRIGHTENING) != 0 || a.bFRIGHTENED || t.bFRIGHTENING)) way = way.times(-1);
		if (a.floorZ - a.dropoffZ > a.maxDropoffHeight && a.pos.z() <= a.floorZ && !a.bDROPOFF && !a.bONMOBJ && !a.bFLOAT) {
			// Standing over an edge: walk away from it.
			double dx = 0, dy = 0, x = a.pos.x(), y = a.pos.y(), z = a.pos.z();
			for (Line l : a.level.blockmap.lines(x, y, a.radius)) {
				if (l.back == null || !l.cuts(x, y, a.radius)) continue;
				double f = l.front.sector.floorplane.z(x, y), b = l.back.sector.floorplane.z(x, y), angle;
				if (b == z && f < z - a.maxDropoffHeight) angle = l.angle();
				else if (f == z && b < z - a.maxDropoffHeight) angle = l.angle() + 180;
				else continue;
				dx -= 32 * Rt.sin(angle);
				dy += 32 * Rt.cos(angle);
			}
			if (dx != 0 || dy != 0) {
				a.bAVOIDINGDROPOFF = true;
				newDir(a, dx, dy);
				a.bAVOIDINGDROPOFF = false;
				a.movecount = 1;
				return;
			}
		}
		if (t.health > 0 && !a.IsFriend(t) && a.bAVOIDMELEE) {
			double dist = a.Distance2D(t);
			if (t.player == null ? t.missileState == null && dist < (t.meleeRange + t.radius) * 2 : t.player.readyWeapon != null && (t.player.readyWeapon.weaponFlags & MELEE_WEAPON) != 0 && dist < 192) {
				a.strafecount = random("enemystrafe") & 15;
				way = way.times(-1);
			}
		}
		newDir(a, way.x(), way.y());
		if (a.strafecount != 0) a.movecount = a.strafecount;
	}

	private static void randomDir(Actor a) {
		int old = a.movedir < 0 ? NONE : a.movedir, back = OPPOSITE[old];
		Actor p = Globals.players[0] == null ? null : Globals.players[0].mo;
		if (a.bFRIENDLY && !a.bDONTFOLLOWPLAYERS && p != null && ((random("newchasedir") & 1) != 0 || !Sight.check(a, p, 0))) {
			// Friends come back to the player.
			double dx = p.pos.x() - a.pos.x(), dy = p.pos.y() - a.pos.y();
			int d0 = dx > 128 ? 0 : dx < -128 ? 4 : NONE, d1 = dy < -128 ? 6 : dy > 128 ? 2 : NONE;
			if (d0 != NONE && d1 != NONE) {
				a.movedir = DIAGONAL[(dy < 0 ? 2 : 0) + (dx > 0 ? 1 : 0)];
				if (a.movedir != back && tryDir(a, a.movedir)) return;
			}
			if (random("newchasedir") > 200 || Math.abs(dy) > Math.abs(dx)) {
				int t = d0;
				d0 = d1;
				d1 = t;
			}
			if (d0 != back && d0 != NONE && tryDir(a, d0)) return;
			if (d1 != back && d1 != NONE && tryDir(a, d1)) return;
		}
		if (random("newchasedir") < 150 && tryDir(a, a.movedir)) return;
		int turn = (random("newchasedir") & 1) != 0 ? -1 : 1;
		if (old == NONE) old = random("newchasedir") & 7;
		for (int d = old + turn & 7; d != old; d = d + turn & 7) if (d != back && tryDir(a, d)) return;
		if (back != NONE && tryDir(a, back)) {
			a.movecount = random("newchasedir") & 15;
			return;
		}
		a.movedir = NONE;
	}

	/** Turns by 45 degrees towards the walking direction. */
	private static void turn(Actor a) {
		a.angle = Math.floor(a.angle / 45) * 45;
		double d = Actor.turn(a.movedir * 45 - a.angle);
		if (d < 0) a.angle -= 45;
		else if (d > 0) a.angle += 45;
	}

	static void wander(Actor a, int flags) {
		a.bINCOMBAT = false;
		if (a.bINCONVERSATION || a.bSTANDSTILL) return;
		if (a.reactionTime != 0) {
			a.reactionTime--;
			return;
		}
		if ((flags & NO_DIRECTION_TURN) == 0 && a.movedir < NONE) turn(a);
		if (--a.movecount < 0 && (flags & NO_RANDOM_TURN) == 0 || !walk(a) && (flags & STOP_IF_BLOCKED) == 0) {
			randomDir(a);
			a.movecount += 5;
		}
	}

	// ---- looking ----

	static boolean visible(Actor a, Actor o, boolean allaround, LookExParams p) {
		if (o == null || o.bMVISBLOCKED) return false;
		double max = p == null ? 0 : p.maxDist, min = p == null ? 0 : p.minDist, fov = allaround ? 0 : p == null ? 180 : p.fov, dist = a.Distance2D(o);
		if (max != 0 && dist > max || min != 0 && dist < min) return false;
		if (fov != 0 && Math.abs(Actor.turn(a.AngleTo(o, false) - a.angle)) > fov / 2 && (min != 0 || dist > a.meleeRange + a.radius)) return false;
		return Sight.check(a, o, Sight.SEE_PAST_SHOOTABLE_LINES);
	}

	private static boolean targetable(Actor a, PlayerInfo p, boolean allaround, LookExParams params) {
		Actor o = p.mo;
		if (o == null || !o.bSHOOTABLE || a.IsFriend(o) || (p.cheats & NOTARGET) != 0 || p.health <= 0 || !visible(a, o, allaround, params)) return false;
		if (a.bSEEINVISIBLE || !o.bSHADOW && !o.bGHOST) return true;
		return !(o.Distance2D(a) > 128 && o.vel.xy().lengthSquared() < 25) && random("lookforplayers") >= 225;
	}

	private static boolean enemy(Actor a, Actor o, LookExParams params) {
		if (!o.bSHOOTABLE || o == a || o.health <= 0 || o.bDORMANT || !o.bISMONSTER || o.bNEVERTARGET) return false;
		boolean check = a.bFRIENDLY ? !o.bFRIENDLY || !a.IsFriend(o) : a.bSEEFRIENDLYMONSTERS && o.bFRIENDLY;
		if (!check) return false;
		Actor t = o.target;
		// Somebody else is already busy with this one.
		if (t != null && t.target == o && random("skiptarget") > 100 && a.IsFriend(t) && t.health * 2 >= t.SpawnHealth()) return false;
		return visible(a, o, true, params);
	}

	private static boolean lookForEnemies(Actor a, LookExParams params) {
		Actor o = a.level.blockmap.search(a, a.friendlySeeBlocks, x -> enemy(a, x, params));
		if (o != null) {
			a.target = o;
			return true;
		}
		return rememberEnemy(a);
	}

	private static boolean rememberEnemy(Actor a) {
		if (a.target != null || a.lastEnemy == null || a.lastEnemy.health <= 0) return false;
		if (!a.IsFriend(a.lastEnemy)) a.target = a.lastEnemy;
		a.lastEnemy = null;
		return a.target != null;
	}

	static boolean lookForPlayers(Actor a, boolean allaround, LookExParams params) {
		if (a.bFRIENDLY) {
			boolean r = lookForEnemies(a, params);
			return r || a.friendPlayer != 0;
		}
		if (a.bSEEFRIENDLYMONSTERS && lookForEnemies(a, params)) return true;
		PlayerInfo p = Globals.players[0];
		if (p != null && targetable(a, p, allaround, params)) {
			a.target = p.mo;
			return true;
		}
		return rememberEnemy(a);
	}

	private static void seeSound(Actor a, boolean loud) { Sounds.play(a, a.seeSound, Sounds.VOICE, 0, 1, loud ? Sounds.NONE : Sounds.NORMAL, 0, 0); }

	static void look(Actor a) {
		if (a.bINCONVERSATION) return;
		a.threshold = 0;
		Actor t = a.bNOSECTOR ? a.curSector.soundtarget : a.lastHeard;
		if (t != null && t.health <= 0) t = null;
		if (t != null && t.player != null && ((t.player.cheats & NOTARGET) != 0 || !t.bFRIENDLY)) return;
		if (a.bSTEALTH) a.visdir = -1;
		boolean seen = false;
		if (t != null && t.bSHOOTABLE) {
			if (a.IsFriend(t)) {
				seen = lookForPlayers(a, a.bLOOKALLAROUND, null);
				if (!seen) {
					if (a.seeState != null) a.SetState(a.seeState, false);
					else wander(a, 0);
				}
			} else {
				a.target = t;
				seen = !a.bAMBUSH || Sight.check(a, t, Sight.SEE_PAST_BLOCK_EVERYTHING);
			}
		}
		if (a.bDestroyed || !seen && !lookForPlayers(a, a.bLOOKALLAROUND, null)) return;
		seeSound(a, a.bBOSS || a.bFULLVOLSEE);
		if (a.target != null && a.seeState != null) a.SetState(a.seeState, false);
	}

	static void lookEx(Actor a, int flags, double minSee, double maxSee, double maxHear, double fov, State to) {
		if (a.bINCONVERSATION) return;
		LookExParams p = new LookExParams();
		p.fov = fov == 0 ? 180 : fov;
		p.minDist = minSee;
		p.maxDist = maxSee;
		p.maxHeardist = maxHear;
		p.flags = flags;
		p.seestate = to;
		a.threshold = 0;
		Actor t = null;
		if ((flags & NO_SOUND) == 0) {
			t = a.bNOSECTOR ? a.curSector.soundtarget : a.lastHeard;
			if (t != null && t.health <= 0) t = null;
			else if (t != null && maxHear != 0 && a.Distance2D(t) > maxHear) a.lastHeard = t = null;
		}
		if (t != null && t.player != null && (t.player.cheats & NOTARGET) != 0) return;
		if (a.bSTEALTH) a.visdir = -1;
		boolean seen = false;
		if (t != null && t.bSHOOTABLE) {
			if (a.IsFriend(t)) {
				if (!a.bSTANDSTILL) {
					seen = (flags & NO_SIGHT) == 0 && lookForPlayers(a, a.bLOOKALLAROUND, p);
					if (!seen && !a.bINCHASE) {
						if (to != null || a.seeState != null) a.SetState(to != null ? to : a.seeState, false);
						else wander(a, 0);
					}
				}
			} else {
				a.target = t == a ? null : t;
				if (a.target != null) {
					double dist = a.Distance2D(t);
					seen = !a.bAMBUSH || Sight.check(a, t, Sight.SEE_PAST_BLOCK_EVERYTHING) && (minSee == 0 || dist > minSee) && (maxSee == 0 || dist < maxSee);
				}
			}
		}
		if (a.bDestroyed || !seen && ((flags & NO_SIGHT) != 0 || !lookForPlayers(a, a.bLOOKALLAROUND, p))) return;
		if ((flags & NO_SEE_SOUND) == 0) seeSound(a, (flags & FULL_VOLUME) != 0);
		if (a.target != null && !a.bINCHASE && (flags & NO_JUMP) == 0) a.SetState(to != null ? to : a.seeState, false);
	}

	static void look2(Actor a) {
		if (a.bINCONVERSATION) return;
		a.threshold = 0;
		Actor t = a.lastHeard;
		if (t != null && t.health > 0 && t.bSHOOTABLE) {
			if (a.bFRIENDLY != t.bFRIENDLY) {
				if (!a.bAMBUSH || Sight.check(a, t, Sight.SEE_PAST_BLOCK_EVERYTHING)) {
					a.target = t;
					a.threshold = 10;
					a.SetState(a.seeState, false);
					return;
				}
			} else if (lookForPlayers(a, a.bLOOKALLAROUND, null)) {
				a.SetState(a.seeState, false);
				a.bINCOMBAT = true;
				return;
			}
		}
		if (random("look2") < 30) a.SetState(a.spawnState.plus((random("look2") & 1) + 1), false);
		if (!a.bDestroyed && !a.bSTANDSTILL && random("look2") < 40) a.SetState(a.spawnState.plus(3), false);
	}

	/** The nearest squares first, like the rough search for the next target of a missile. */
	static Actor roughSearch(Actor a, int distance, boolean seekable, double fov) {
		Predicate<Actor> ok = o -> o != a && (!seekable || Attack.canSeek(a, o)) && (fov <= 0 || Math.abs(Actor.turn(a.AngleTo(o, false) - a.angle)) <= fov) && okayToAttack(a, o);
		return a.level.blockmap.search(a, distance, ok);
	}

	static boolean okayToAttack(Actor a, Actor o) {
		if (o == a || o.player == null && !o.bISMONSTER || !o.bSHOOTABLE || o.bDORMANT || o.bNEVERTARGET) return false;
		PlayerInfo p = Globals.players[0];
		Actor f = a.bSUMMONEDMONSTER ? a.tracer : a.bMISSILE ? a.target : a.bFRIENDLY && a.friendPlayer != 0 && p != null ? p.mo : a;
		if (f == null || o == f || f.IsFriend(o) || o.bSUMMONEDMONSTER && o.tracer == f || a.bFRIENDLY && o.bFRIENDLY && a.IsFriend(o) || !Sight.check(a, o, 0)) return false;
		return !a.bSCREENSEEKER || Math.abs(Actor.turn(f.AngleTo(o, false) - f.angle)) < 30 * 256 / 360.0;
	}

	// ---- chasing ----

	/** "melee" and "missile" are the states to attack with, or null. */
	static void chase(Actor a, State melee, State missile, int flags) {
		if (a.bINCONVERSATION || a.bINCHASE) return;
		a.bINCHASE = true;
		pursue(a, melee, missile, flags);
		a.bINCHASE = false;
	}

	private static void pursue(Actor a, State melee, State missile, int flags) {
		boolean fast = (flags & FAST) != 0, stay = (flags & DONT_MOVE) != 0;
		if (a.bSTEALTH) a.visdir = -1;
		if (a.reactionTime != 0) a.reactionTime--;
		if (a.target != null && (a.target.bINVISIBLE || a.target.bMINVISIBLE)) a.target = null;
		if (a.threshold != 0) {
			if (a.target == null || a.target.health <= 0) a.threshold = 0;
			else a.threshold--;
		}
		if (a.strafecount != 0) face(a, a.target, 0, 270, 0, 0, 0, 0);
		else if ((flags & NO_DIRECTION_TURN) == 0 && a.movedir < NONE) turn(a);
		if (a.target != null && (a.target.health <= 0 || a.IsFriend(a.target))) a.target = null;
		if (a.bFRIENDLY && a.target == null && Globals.players[0] != null) {
			Actor by = Globals.players[0].attacker;
			if (by != null && by.health > 0 && by.bSHOOTABLE && random("newchasedir") < 80 && !by.bFRIENDLY) a.target = by;
		}
		if (a.target == null || !a.target.bSHOOTABLE) {
			if (a.target != null && a.target.bNONSHOOTABLE) {
				a.lastEnemy = a.target;
				a.threshold = 0;
			}
			if (lookForPlayers(a, (flags & DONT_LOOK_ALL_AROUND) == 0, null) && a.target != null) return;
			if (a.target == null) {
				if ((flags & DONT_IDLE) == 0 && !a.bFRIENDLY) a.SetIdle(false);
				else if (!stay) wander(a, 0);
				return;
			}
		}
		if (a.bJUSTATTACKED) {
			a.bJUSTATTACKED = false;
			if (!a.bALWAYSFAST && !stay && (flags & (NO_POST_ATTACK_TURN | STOP_IF_BLOCKED)) == 0) newChaseDir(a);
			if ((flags & STOP_IF_BLOCKED) != 0) a.movecount = random("trywalk") & 15;
			return;
		}
		if (fast && !stay) {
			if (a.fastChaseStrafeCount > 0) a.fastChaseStrafeCount--;
			else {
				a.fastChaseStrafeCount = 0;
				a.vel = new Vec3(0, 0, a.vel.z());
				if (a.Distance2D(a.target) < 640 && random("chase") < 100) {
					a.VelFromAngle(13, a.AngleTo(a.target, false) + (random("chase") < 128 ? 90 : -90));
					a.fastChaseStrafeCount = 3;
				}
			}
		}
		Actor t = a.target;
		if ((t.player == null || (t.player.cheats & FRIGHTENING) == 0 && !t.bFRIGHTENING) && !a.bFRIGHTENED || random("scaredycat") < 43) {
			if (melee != null && inMelee(a, -1)) {
				Sounds.play(a, a.attackSound, Sounds.WEAPON, 0, 1, Sounds.NORMAL, 0, 0);
				a.SetState(melee, false);
				return;
			}
			if (missile != null && (a.bALWAYSFAST || a.movecount == 0) && wantsToShoot(a)) {
				a.SetState(missile, false);
				a.bJUSTATTACKED = a.bINCOMBAT = true;
				return;
			}
		}
		if (a.strafecount != 0) a.strafecount--;
		if (!stay && (!fast || a.fastChaseStrafeCount == 0)) {
			Vec2 old = a.pos.xy();
			String floor = a.floorpic;
			if (--a.movecount < 0 && (flags & NO_RANDOM_TURN) == 0 || !walk(a) && (flags & STOP_IF_BLOCKED) == 0) newChaseDir(a);
			if (a.bCANTLEAVEFLOORPIC && !a.floorpic.equals(floor)) {
				Move.tryMove(a, old, 0, null, new FCheckPosition(), false);
				if ((flags & STOP_IF_BLOCKED) == 0) newChaseDir(a);
			}
		} else if (stay && a.movecount > 0) a.movecount--;
		if ((flags & NO_ACTIVE) == 0 && random("chase") < 3) activeSound(a);
	}

	static void activeSound(Actor a) {
		if (!a.activeSound.isEmpty() && !Sounds.playing(a, Sounds.VOICE, "")) Sounds.play(a, a.activeSound, Sounds.VOICE, 0, 1, a.bFULLVOLACTIVE ? Sounds.NONE : Sounds.IDLE, 0, 0);
	}

	static void face(Actor a, Actor o, double maxTurn, double maxPitch, double angleOffset, double pitchOffset, int flags, double zAdd) {
		if (o == null) return;
		if (a.bSTEALTH) a.visdir = 1;
		a.bAMBUSH = false;
		double to = a.AngleTo(o, false), d = Actor.turn(to - a.angle);
		if (maxTurn != 0 && maxTurn < Math.abs(d)) a.angle += d < 0 ? -(maxTurn + angleOffset) : maxTurn + angleOffset;
		else a.angle = to + angleOffset;
		if (maxPitch <= 180) {
			double bob = o.GetBobOffset(0), sz = a.pos.z() + 32 + a.GetBobOffset(0), tz = o.pos.z() + 32 + bob;
			if (tz >= o.top()) tz = o.center();
			if (sz >= a.top()) sz = a.center();
			if ((flags & 1) != 0) tz = o.pos.z() + bob;
			if ((flags & 2) != 0) tz = o.center() + bob;
			if ((flags & 4) != 0) tz = o.top() + bob;
			double p = -Math.toDegrees(Math.atan2(tz + zAdd - sz, a.Distance2D(o)));
			if (maxPitch != 0) a.pitch += Math.clamp(p - a.pitch, -maxPitch, maxPitch);
			else a.pitch = p;
			a.pitch += pitchOffset;
		}
		if (maxTurn == 0 && a.angle == to && Attack.shadowed(a, o)) a.angle += Rng.get("facetarget").random2() * (45 / 256.0) * a.shadowAimFactor * o.shadowPenaltyFactor;
	}

	// ---- raising the dead ----

	static State raiseState(Actor a) {
		if (!a.bCORPSE || a.tics != -1 && !a.curState.canRaise || a.zclass.isA("playerpawn")) return null;
		return a.FindState("raise", false);
	}

	static boolean resurrect(Actor a, boolean vile) {
		if (a.movedir < 0 || a.movedir >= NONE) return false;
		double s = Math.abs(a.speed), x = a.pos.x() + s * X[a.movedir], y = a.pos.y() + s * Y[a.movedir];
		for (Actor c : a.level.blockmap.things(x, y, 32)) {
			State up = raiseState(c);
			if (up == null || c.pos.z() > a.top() + 64 || c.top() < a.pos.z() - 64) continue;
			Actor def = (Actor) c.zclass.defaults();
			double max = def.radius + a.radius;
			if (Math.abs(c.pos.x() - x) > max || Math.abs(c.pos.y() - y) > max) continue;
			c.vel = new Vec3(0, 0, c.vel.z());
			double height = c.height;
			boolean solid = c.bSOLID;
			c.bSOLID = true;
			c.height = def.height;
			boolean fits = Move.checkPosition(c, c.pos.xy(), new FCheckPosition(), false);
			c.bSOLID = solid;
			c.height = height;
			if (!fits || !a.CanResurrect(c, false) || !c.CanResurrect(a, true)) continue;
			Actor old = a.target;
			a.target = c;
			face(a, c, 0, 270, 0, 0, 0, 0);
			if (a.bFRIENDLY) {
				if (a.lastEnemy == old || a.lastEnemy == c) a.lastEnemy = null;
				if (old == c) old = null;
			}
			a.target = old;
			State heal = a.FindState("heal", false);
			ZClass av = pinkvalley.script.Scripts.current.find("archvile");
			if (heal == null && vile && av != null) heal = av.findState("heal", false);
			if (heal != null) a.SetState(heal, false);
			Sounds.play(c, "vile/raise", Sounds.BODY, 0, 1, Sounds.IDLE, 0, 0);
			c.height = def.height;
			c.radius = def.radius;
			Combat.revive(c);
			c.CopyFriendliness(a, false, true);
			c.SetState(up, false);
			return true;
		}
		return false;
	}
}
