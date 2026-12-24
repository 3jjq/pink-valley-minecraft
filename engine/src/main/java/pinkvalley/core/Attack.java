package pinkvalley.core;

import java.util.ArrayList;
import java.util.List;
import pinkvalley.script.Rng;
import pinkvalley.script.ZClass;

/** Aiming, shots, explosions and flying missiles. Ported from GZDoom's p_map.cpp and p_mobj.cpp. */
final class Attack {
	private Attack() {}

	static final int NO_FRIENDS = 16, CHECK_3D = 2, NON_SHOOTABLE = 4, PORTAL_RESTRICT = 32, NO_WEAPON_CHECK = 64;
	private static final int NO_AUTOAIM = 1 << 14, SEE_ALL = Sight.IGNORE_VISIBILITY | Sight.IGNORE_WATER;
	private static final double AIM_DISTANCE = 35, EPSILON = 1 / 65536.0;

	/** Height a shot starts at, above the middle of the body. */
	static double offset(Actor a, double more) { return a.player != null ? (a.attackZOffset + more) * a.player.crouchfactor : 8 + more; }

	private static double pitchTo(double dist, double z) { return -Math.toDegrees(Math.atan2(z, dist)); }

	static boolean noAutoaim(Actor shooter) { return shooter.player != null && shooter.player.readyWeapon != null && (shooter.player.readyWeapon.weaponFlags & NO_AUTOAIM) != 0; }

	/** Whether aiming at somebody is disturbed because they are hard to see. */
	static boolean shadowed(Actor a, Actor o) { return (!a.bSEEINVISIBLE || a.bSHADOWAIM) && o != null && o.bSHADOW; }

	// ---- autoaim ----

	private static final class Aim {
		Level level;
		Actor shooter, friender, only;
		double range, shootZ, up, down;
		int flags;
		Vec3 start;
		Vec2 way;
		Sector last;
		Plane lastFloor, lastCeiling;
		boolean crossed, unlinked;
		Actor target;
		double pitch, angle;

		void go(double from) {
			crossed = !last.ffloors.isEmpty();
			lastFloor = lastCeiling = null;
			for (F3DFloor r : last.ffloors) {
				if (r.is(F3DFloor.SHOOTTHROUGH) || !r.is(F3DFloor.EXISTS)) continue;
				if (r.bottom.z(start.x(), start.y()) >= start.z() + shooter.height) lastCeiling = r.bottom;
				if (r.top.z(start.x(), start.y()) <= start.z()) lastFloor = r.top;
			}
			for (Traverse.Cross c : Traverse.path(level, start.x(), start.y(), way.x(), way.y(), from, true)) {
				if (c.line() == null ? thing(c) : line(c)) return;
			}
		}

		/** True when the view ends here. */
		private boolean line(Traverse.Cross c) {
			Line l = c.line();
			double f = c.frac(), x = start.x() + way.x() * f, y = start.y() + way.y() * f, dist = range * f;
			int side = l.sideOf(start.x(), start.y());
			if (l.passable() && side == 0) {
				if ((flags & PORTAL_RESTRICT) != 0) return true;
				double rise = Portal.rise(l);
				start = Portal.move(l, start.xy()).at(start.z() + rise);
				way = Actor.RotateVector(way, Portal.turn(l));
				unlinked = true;
				double g = f + 1 / range;
				last = level.sectorAt(start.x() + way.x() * g, start.y() + way.y() * g);
				go(g);
				return true;
			}
			if (l.back == null || !l.is(Line.TWO_SIDED) || l.is(Line.BLOCK_EVERYTHING)) return true;
			Opening o = Opening.of(null, l, x, y, null);
			if (o.range <= 0) return true;
			down = Math.min(down, pitchTo(dist, o.bottom - shootZ));
			up = Math.max(up, pitchTo(dist, o.top - shootZ));
			if (up >= down || !floors(l, side, x, y, dist)) return true;
			last = side == 1 ? l.front.sector : l.back.sector;
			return false;
		}

		private boolean floors(Line l, int side, double x, double y, double dist) {
			Plane nextFloor = null, nextCeiling = null;
			for (int i = 0; i < 2; i++) {
				Sector s = i == 0 ? l.front.sector : l.back.sector;
				for (F3DFloor r : s.ffloors) {
					crossed = true;
					if (r.is(F3DFloor.SHOOTTHROUGH) || !r.is(F3DFloor.EXISTS)) continue;
					double high = pitchTo(dist, r.top.z(x, y) - shootZ), low = pitchTo(dist, r.bottom.z(x, y) - shootZ);
					if (high <= up) {
						if (low >= down) return false;
						if (low > up) {
							up = low;
							if (side != i) nextCeiling = r.bottom;
						}
					} else if (low >= down && high < down) {
						down = high;
						if (side != i) nextFloor = r.top;
					}
					if (up >= down) return false;
				}
			}
			// The caller sets "last" to the sector behind the line; GZDoom checks these planes there.
			lastFloor = nextFloor;
			lastCeiling = nextCeiling;
			return true;
		}

		/** True when the search is over. */
		private boolean thing(Traverse.Cross c) {
			Actor a = c.thing();
			if (a == shooter || only != null && a != only || a.bDestroyed) return false;
			if ((flags & NON_SHOOTABLE) == 0) {
				if (!a.bSHOOTABLE) return false;
				if (a.bGHOST && shooter.player != null && shooter.player.readyWeapon != null && shooter.player.readyWeapon.bTHRUGHOST) return false;
			}
			if (a.bNOTAUTOAIMED) return false;
			double dist = range * c.frac(), x = a.pos.x(), y = a.pos.y();
			if (last == a.curSector && !last.ffloors.isEmpty()) {
				if (lastCeiling != null) up = Math.max(up, pitchTo(dist, lastCeiling.z(x, y) - shootZ));
				if (lastFloor != null) down = Math.min(down, pitchTo(dist, lastFloor.z(x, y) - shootZ));
			}
			double top = pitchTo(dist, a.top() - shootZ), bottom = pitchTo(dist, a.pos.z() - shootZ);
			if (top > down || bottom < up) return false;
			if (crossed && !unlinked && !Sight.check(shooter, a, SEE_ALL)) {
				if (top < up) {
					if (bottom > up) up = bottom;
				} else if (bottom > down && top < down) down = top;
				return up >= down;
			}
			double p = (Math.max(top, up) + Math.min(bottom, down)) / 2;
			if ((flags & CHECK_3D) != 0 && way.length() * c.frac() / Math.cos(Math.toRadians(p)) > range) return true;
			if ((flags & NO_FRIENDS) != 0 && a.IsFriend(friender) && only == null) return false;
			target = a;
			pitch = p;
			angle = a.pos.xy().minus(start.xy()).angle();
			return true;
		}
	}

	/** Pitch towards the next target in a direction; without one the shooter's own. */
	static double aim(Actor t, double angle, double distance, FTranslatedLineTarget found, double vrange, int flags, Actor target, Actor friender) {
		if (vrange == 0) vrange = t.player == null ? 35 : noAutoaim(t) && (flags & NO_WEAPON_CHECK) == 0 ? 0.5 : AIM_DISTANCE;
		Aim a = new Aim();
		a.level = t.level;
		a.flags = flags;
		a.shooter = t;
		a.friender = friender == null ? t : friender;
		a.only = target;
		a.start = t.pos;
		a.way = Vec2.polar(angle, distance);
		a.shootZ = t.center() - t.floorClip + offset(t, 0);
		a.up = t.pitch - vrange;
		a.down = t.pitch + vrange;
		a.range = distance;
		a.last = t.curSector;
		a.go(0);
		if (found != null) {
			found.linetarget = a.target;
			found.angleFromSource = found.attackAngleFromSource = a.angle;
			found.unlinked = a.unlinked && a.target != null;
		}
		return a.target == null ? t.pitch : a.pitch;
	}

	private static final double[] SIDES = {0, 5.625, -5.625};

	static double bulletSlope(Actor a, FTranslatedLineTarget found, int flags) {
		FTranslatedLineTarget f = found == null ? new FTranslatedLineTarget() : found;
		double p = 0;
		for (double d : SIDES) {
			p = aim(a, a.angle + d, 16 * 64, f, 0, flags, null, null);
			if (f.linetarget != null) break;
		}
		return p;
	}

	// ---- shots ----

	private static final int MELEE = 1, NO_RANDOM_PUFF_Z = 2, NO_IMPACT_DECAL = 4, NO_INTERACT = 8, TARGET_IS_SOURCE = 16, OVERRIDE_Z = 32, ABS_OFFSET = 64, ABS_POSITION = 128;

	/** Fires one shot. Returns the puff and the damage done. */
	static Object[] shoot(Actor t, double angle, double distance, double pitch, int damage, String type, ZClass puffType, int flags, FTranslatedLineTarget victim, double sz, double forward, double right) {
		boolean quiet = (flags & NO_INTERACT) != 0;
		if (victim != null) {
			victim.linetarget = null;
			victim.angleFromSource = victim.attackAngleFromSource = 0;
			victim.unlinked = false;
		}
		Actor def = (Actor) puffType.replacement().defaults(), weapon = t.player == null ? null : t.player.readyWeapon;
		if ((type.equals("none") || type.equals("melee") || type.equals("hitscan")) && !def.damageType.equals("none")) type = def.damageType;
		double z = ((flags & OVERRIDE_Z) != 0 ? t.pos.z() : t.center() - t.floorClip + offset(t, 0)) + sz;
		Vec3 from;
		if ((flags & ABS_POSITION) != 0) from = new Vec3(forward, right, sz);
		else if ((flags & ABS_OFFSET) != 0) from = new Vec3(t.pos.x() + forward, t.pos.y() + right, z);
		else {
			Vec2 o = Actor.RotateVector(new Vec2(forward, -right), angle);
			from = new Vec3(t.pos.x() + o.x(), t.pos.y() + o.y(), z);
		}
		Trace tr = new Trace(t.level, from, t.curSector, Trace.direction(angle, pitch), distance);
		tr.walls = Line.BLOCK_EVERYTHING | Line.BLOCK_HITSCAN;
		tr.ignore = t;
		tr.things = a -> a.bSHOOTABLE;
		tr.impact = !quiet && !def.bNOTRIGGER;
		tr.sky = def.bSKYEXPLODE;
		boolean ghosts = def.bTHRUGHOST || weapon != null && weapon.bTHRUGHOST;
		// shortcut: ThruSpecies and ThruBits of puffs are not looked at, add them when a puff in the PK3 has AllowThruFlags.
		tr.skip = a -> a.bSPECTRAL && !def.bSPECTRAL || def.bMTHRUSPECIES && a.GetSpecies().equals(t.GetSpecies()) || ghosts && a.bGHOST;
		int pf = ((flags & MELEE) != 0 ? Combat.PF_MELEERANGE : 0) | ((flags & NO_RANDOM_PUFF_Z) != 0 ? Combat.PF_NORANDOMZ : 0);
		if (!tr.run()) {
			if (!quiet) Sounds.play(t, def.activeSound, Sounds.WEAPON, 0, 1, Sounds.NORMAL, 0, 0);
			return new Object[] {quiet || def.bALWAYSPUFF ? Combat.puff(t, puffType, tr.pos, tr.angle(), pf, null) : null, 0};
		}
		if (tr.hit != Trace.ACTOR) {
			if (tr.hit == Trace.SKY) pf |= Combat.PF_HITSKY;
			if (victim != null) victim.unlinked = tr.throughPortal;
			Actor puff = Combat.puff(t, puffType, tr.pos.minus(tr.dir().times(4)), tr.angle(), pf, null);
			if (puff != null) puff.radius = EPSILON;
			if (!quiet && tr.hit == Trace.WALL && tr.line.portalTarget == null && (flags & NO_IMPACT_DECAL) == 0 && !def.bNODECAL) decal(t, puff, def.bFORCEDECAL, tr);
			return new Object[] {puff, 0};
		}
		Actor hit = tr.actor, puff = null;
		if (quiet || def.bPUFFONACTORS || hit.bNOBLOOD || hit.bINVULNERABLE || hit.bDORMANT)
			puff = Combat.puff(t, puffType, tr.pos, tr.angle(), pf | Combat.PF_HITTHING | (hit.bNOBLOOD ? 0 : Combat.PF_HITTHINGBLEED), hit);
		if (victim != null) {
			victim.linetarget = hit;
			victim.attackAngleFromSource = tr.angle();
			victim.angleFromSource = tr.throughPortal ? tr.angle() : t.AngleTo(hit, false);
			victim.unlinked = tr.throughPortal;
		}
		if (quiet) return new Object[] {puff, 0};
		if (def.poisonDamage > 0 && def.poisonDuration != Integer.MIN_VALUE) Combat.poison(hit, puff == null ? t : puff, t, def);
		int dealt = damage;
		boolean temporary = false;
		if (damage != 0 || def.bFORCEPAIN || def.bCAUSEPAIN) {
			int f = Combat.INFLICTOR_IS_PUFF | Combat.USEANGLE | (t.player != null ? Combat.PLAYERATTACK : 0) | (weapon != null && weapon.bPIERCEARMOR ? Combat.NO_ARMOR : 0);
			if (puff == null) {
				puff = Combat.puff(t, puffType, tr.pos, 0, pf | Combat.PF_HITTHING | Combat.PF_TEMPORARY, null);
				temporary = true;
			}
			dealt = Combat.damage(hit, puff == null ? t : puff, (flags & TARGET_IS_SOURCE) != 0 && t.target != null ? t.target : t, damage, type, f, tr.angle());
		}
		if (!def.bBLOODLESSIMPACT) {
			hit.SpawnLineAttackBlood(t, tr.pos, tr.angle(), damage, dealt);
			if (damage != 0) Combat.traceBleed(dealt > 0 ? dealt : damage, tr.pos, hit, tr.angle(), pitch);
		}
		if (temporary && puff != null) {
			puff.Destroy();
			puff = null;
		}
		return new Object[] {puff, damage == 0 ? 0 : dealt};
	}

	private static void decal(Actor shooter, Actor puff, boolean forced, Trace tr) {
		Actor weapon = shooter.player == null ? null : shooter.player.readyWeapon;
		String own = weapon != null ? decal(weapon) : decal(shooter), other = decal(puff);
		String d = own == null || forced && other != null ? other : own;
		if (d != null) Decals.spawn(shooter.level, d, tr, 0);
	}

	private static String decal(Actor a) {
		String d = a == null ? null : a.zclass.info("decal");
		return d == null || d.isEmpty() ? null : d.toLowerCase(java.util.Locale.ROOT);
	}

	/** A shot that goes through everybody. */
	static void rail(Actor source, int damage, double side, double up, int flags, ZClass puffType, double turn, double tilt, double distance, int limit) {
		// Flags 2, 16 and 32 are RGF_NOPIERCING, CENTERZ and NORANDOMPUFFZ.
		Actor def = (Actor) puffType.replacement().defaults();
		String type = def.damageType.equals("none") ? "railgun" : def.damageType;
		double angle = source.angle + turn, pitch = source.pitch + tilt;
		double z = source.center() - source.floatSpeed + up - source.floorClip + ((flags & 16) == 0 ? offset(source, 0) : 0);
		record Hit(Actor who, Vec3 pos, double angle) {}
		List<Hit> hits = new ArrayList<>();
		Trace tr = new Trace(source.level, source.pos.xy().plus(Vec2.polar(angle - 90, side)).at(z), source.curSector, Trace.direction(angle, pitch), distance);
		tr.walls = Line.BLOCK_EVERYTHING;
		tr.ignore = source;
		tr.things = a -> a.bSHOOTABLE;
		tr.impact = !def.bNOTRIGGER;
		tr.skip = a -> {
			if (def.bALLOWTHRUFLAGS && (def.bTHRUGHOST && a.bGHOST || def.bMTHRUSPECIES && a.GetSpecies().equals(source.GetSpecies()))) return true;
			if (a.bINVULNERABLE && !def.bFOILINVUL) return false;
			hits.add(new Hit(a, tr.probe, tr.angle()));
			return (flags & 2) == 0 && (limit == 0 || hits.size() < limit) && !a.bSTOPRAILS;
		};
		tr.run();
		int pf = (flags & 32) != 0 ? Combat.PF_NORANDOMZ : 0;
		Actor stand = Actor.Spawn(puffType, source.pos, 1);
		for (Hit h : hits) {
			boolean dry = h.who.bNOBLOOD || h.who.bDORMANT || h.who.bINVULNERABLE && !def.bFOILINVUL, bleed = !dry && !def.bBLOODLESSIMPACT;
			Actor puff = dry || def.bALWAYSPUFF ? Combat.puff(source, puffType, h.pos, h.angle, pf | Combat.PF_HITTHING | (dry ? 0 : Combat.PF_HITTHINGBLEED), h.who) : null;
			if (puff == null) puff = stand;
			int f = Combat.INFLICTOR_IS_PUFF | Combat.USEANGLE | (def.bFOILINVUL ? Combat.FOILINVUL : 0) | (def.bFOILBUDDHA ? Combat.FOILBUDDHA : 0) | (source.player != null ? Combat.PLAYERATTACK : 0);
			if (def.poisonDamage > 0 && def.poisonDuration != Integer.MIN_VALUE) Combat.poison(h.who, puff == null ? source : puff, source, def);
			int dealt = Combat.damage(h.who, puff == null ? source : puff, source, damage, type, f, h.angle);
			if (bleed) {
				Combat.spawnBlood(h.who, h.pos, h.angle, dealt > 0 ? dealt : damage);
				Combat.traceBleed(dealt > 0 ? dealt : damage, h.pos, h.who, h.angle, pitch);
			}
		}
		if (tr.hit == Trace.WALL || tr.hit == Trace.FLOOR || tr.hit == Trace.CEILING) {
			Actor puff = def.bALWAYSPUFF ? Combat.puff(source, puffType, tr.pos, tr.angle(), pf, null) : null;
			if (tr.hit == Trace.WALL) decal(source, puff, def.bFORCEDECAL, tr);
		}
		if (stand != null) stand.Destroy();
	}

	// ---- explosions ----

	private static final int HURT_SOURCE = 1, NO_IMPACT_DAMAGE = 2, SOURCE_IS_SPOT = 4, NO_DAMAGE = 8, THRUST_Z = 16, OLD_RADIUS = 32, THRUSTLESS = 64, NO_ALLIES = 128, CIRCULAR = 256, CIRCULAR_THRUST = 512;

	static int blast(Actor spot, Actor source, int damage, double distance, String type, int flags, double full, String species) {
		if (distance <= 0) return 0;
		full = Math.clamp(full, 0, Math.max(0, distance - 1));
		if ((flags & SOURCE_IS_SPOT) != 0) source = spot;
		Integer group = spot.zclass.info("splashgroup");
		List<Actor> targets = new ArrayList<>();
		for (Actor t : spot.level.blockmap.things(spot.pos.x(), spot.pos.y(), distance)) {
			if (Math.abs(t.pos.x() - spot.pos.x()) >= t.radius + distance || Math.abs(t.pos.y() - spot.pos.y()) >= t.radius + distance) continue;
			if (!t.bSHOOTABLE && !t.bVULNERABLE || t.bNORADIUSDMG && !spot.bFORCERADIUSDMG) continue;
			if ((flags & HURT_SOURCE) == 0 && (t == source || t == spot)) continue;
			Integer g = t.zclass.info("splashgroup");
			if (g != null && g != 0 && g.equals(group)) continue;
			if (source != null && t.player == null && (source.bDONTHARMCLASS && t.zclass == source.zclass || source.bDONTHARMSPECIES && t.GetSpecies().equals(source.GetSpecies()))) continue;
			if (!species.equals("none") && !t.species.equals(species)) continue;
			if ((flags & NO_ALLIES) != 0 && source != null && source.IsFriend(t) && t != source && t != spot) continue;
			targets.add(t);
		}
		int count = 0;
		for (Actor t : targets) {
			if (t.bDestroyed) continue;
			int before = t.health;
			if ((flags & NO_DAMAGE) == 0 && (spot.bOLDRADIUSDMG || t.bOLDRADIUSDMG || (flags & OLD_RADIUS) != 0)) {
				double dist = Math.max(0, Math.max(Math.abs(t.pos.x() - spot.pos.x()), Math.abs(t.pos.y() - spot.pos.y())) - t.radius);
				if (dist >= distance || !Sight.check(t, spot, SEE_ALL)) continue;
				int d = (int) ((int) (damage * (distance - Math.max(0, dist - full)) / distance) * t.radiusDamageFactor);
				if (d <= 0 && (d < 0 || !spot.bFORCEZERORADIUSDMG)) continue;
				int dealt = Combat.damage(t, spot, source, d, type, Combat.EXPLOSION, 0);
				Combat.traceBleed(dealt > 0 ? dealt : d, t, spot);
				if (t.health < before) count++;
				continue;
			}
			double points = damage(spot, t, damage, distance, full, (flags & CIRCULAR) != 0) * t.radiusDamageFactor, check = (int) points * (double) damage;
			if (check < 0 || check == 0 && !spot.bFORCEZERORADIUSDMG || !Sight.check(t, spot, SEE_ALL)) continue;
			int d = Math.abs((int) points), dealt = d;
			boolean thrustless = (flags & THRUSTLESS) != 0, harmless = (flags & NO_DAMAGE) != 0;
			if (!harmless) {
				dealt = Combat.damage(t, spot, source, d, type, thrustless ? Combat.EXPLOSION | Combat.THRUSTLESS : Combat.EXPLOSION, 0);
				if (t.health < before) count++;
			} else if (t.player == null && ((flags & NO_IMPACT_DAMAGE) == 0 || thrustless) && !t.bDONTTHRUST) t.bBLASTED = true;
			if (t.bICECORPSE) continue;
			if (!harmless && !spot.bBLOODLESSIMPACT) Combat.traceBleed(dealt > 0 ? dealt : d, t, spot);
			if (thrustless || !harmless && spot.bNODAMAGETHRUST || source != null && source.bNODAMAGETHRUST || t.bDONTTHRUST) continue;
			double thrust = points * 0.5 / t.mass;
			if ((flags & CIRCULAR_THRUST) != 0) t.vel = t.vel.plus(t.pos.plusZ(t.height / 2).minus(spot.pos.plusZ(spot.height / 2)).unit().times(thrust));
			else {
				t.Thrust(thrust, spot.AngleTo(t, false));
				if (!harmless || (flags & THRUST_Z) != 0) t.vel = t.vel.plus(0, 0, (t.center() - spot.pos.z()) * thrust * (source == t ? 0.8 : 0.5));
			}
		}
		return count;
	}

	private static double damage(Actor spot, Actor t, int damage, double distance, double full, boolean round) {
		double len;
		if (round) len = spot.Distance3D(t);
		else {
			len = Math.max(Math.abs(t.pos.x() - spot.pos.x()), Math.abs(t.pos.y() - spot.pos.y()));
			double z = spot.pos.z();
			if (z < t.pos.z() || z >= t.top()) {
				double dz = z > t.pos.z() ? z - t.top() : t.pos.z() - z;
				len = len <= t.radius ? dz : Math.hypot(len - t.radius, dz);
			} else len = Math.max(0, len - t.radius);
		}
		return damage * (1 - Math.max(0, len - full) / (distance - full));
	}

	// ---- missiles ----

	static void spawnSound(Actor m, Actor by) {
		if (m.bSPAWNSOUNDSOURCE && by != null) Sounds.play(by, m.seeSound, Sounds.WEAPON, 0, 1, Sounds.NORMAL, 0, 0);
		else Sounds.play(m, m.seeSound, m.bSPAWNSOUNDSOURCE ? Sounds.WEAPON : Sounds.VOICE, 0, 1, Sounds.NORMAL, 0, 0);
	}

	/** Moves a new missile out of its shooter. False when it hit something right away. */
	static boolean launch(Actor m, double max) {
		if (m.bRANDOMIZE && m.tics > 0) m.tics = Math.max(1, m.tics - (Rng.get("checkmissilespawn").next() & 3));
		Vec3 way = Vec3.ZERO;
		if (max > 0) {
			way = m.vel;
			do way = way.times(0.5); while (way.xy().lengthSquared() >= max * max);
		}
		m.pos = m.pos.plus(way);
		m.curSector = m.level.sectorAt(m.pos.x(), m.pos.y());
		FCheckPosition tm = new FCheckPosition();
		tm.doRipping = m.bRIPPER;
		boolean m1 = m.bACTIVATEMCROSS, m2 = m.bACTIVATEPCROSS;
		m.bACTIVATEMCROSS = m.bACTIVATEPCROSS = false;
		if (!Move.tryMove(m, m.pos.xy(), 0, null, tm, true) && (m.blockingMobj == null || !m.bRIPPER || m.blockingMobj.bDONTRIP)) {
			m.ClearCounters();
			if ((!m.bMISSILE || m.bMBFBOUNCER) && m.blockingLine != null) Physics.bounceWall(m);
			else Combat.explode(m, m.blockingLine, m.blockingMobj, false, "none");
			return false;
		}
		m.bACTIVATEMCROSS = m1;
		m.bACTIVATEPCROSS = m2;
		m.prev = m.pos;
		return true;
	}

	/** "z" is above the feet of the source, or one of the special heights of Level. */
	static Object[] byPlayer(Actor source, ZClass type, double angle, double x, double y, double z, FTranslatedLineTarget found, boolean nofreeaim, boolean noautoaim, int flags) {
		if (type == null) return new Object[] {null, null};
		FTranslatedLineTarget f = found == null ? new FTranslatedLineTarget() : found;
		if (angle >= 1e30) angle = source.angle;
		double an = angle, pitch = source.pitch, range = ((Actor) type.defaults()).maxtargetrange;
		f.linetarget = null;
		if ((flags & NO_WEAPON_CHECK) != 0 || source.player == null || source.player.readyWeapon == null || !noAutoaim(source) && !noautoaim) {
			for (double d : SIDES) {
				an = angle + d;
				pitch = aim(source, an, range > 0 ? range * 64 : 16 * 64, f, nofreeaim ? 35 : 0, flags, null, null);
				if (f.linetarget != null) break;
			}
			if (f.linetarget == null) {
				an = angle;
				if (nofreeaim) pitch = 0;
			}
		}
		if (z != Level.ON_FLOOR && z != Level.ON_CEILING) z = Math.max(source.floorZ, source.pos.z() + z + source.height / 2 - source.floorClip + offset(source, -4));
		Actor m = Actor.create(source.level, type.replacement(), source.pos.x() + x, source.pos.y() + y, z, false);
		if (m == null) return new Object[] {null, null};
		spawnSound(m, source);
		m.target = source;
		m.angle = an;
		if (m.bFLOORHUGGER || m.bCEILINGHUGGER) m.VelFromAngle(m.speed, an);
		else m.Vel3DFromAngle(m.speed, an, pitch);
		if (m.bSPECTRAL) m.SetFriendPlayer(source.player);
		return new Object[] {launch(m, source.radius) ? m : null, m};
	}

	static Actor toward(Vec3 pos, Actor source, Actor dest, ZClass type, boolean check, Actor owner) {
		if (type == null || dest == null) return null;
		double z = pos.z();
		if (z != Level.ON_FLOOR && z != Level.ON_CEILING) z -= source.floorClip;
		Actor m = Actor.create(source.level, type.replacement(), pos.x(), pos.y(), z, false);
		if (m == null) return null;
		spawnSound(m, source);
		m.target = owner == null ? source : owner;
		Vec3 v = dest.pos.minus(source.pos);
		if (m.bFLOORHUGGER || m.bCEILINGHUGGER) v = v.withZ(0);
		// Aims at the body and not at the feet when the missile starts higher than the target.
		else if (z - source.pos.z() >= dest.height) v = v.plusZ(dest.height - z + source.pos.z());
		m.vel = v.unit().times(m.speed);
		if (shadowed(source, dest)) {
			double off = Rng.get("spawnmissile").random2() * (22.5 / 256) * source.shadowAimFactor * dest.shadowPenaltyFactor;
			m.vel = m.vel.withXy(Actor.RotateVector(m.vel.xy(), off));
		}
		if (m.vel.x() != 0 || m.vel.y() != 0) m.angle = m.vel.xy().angle();
		if (m.bSPECTRAL) m.SetFriendPlayer(m.target.player);
		return !check || launch(m, source.radius) ? m : null;
	}

	/** "z" is absolute here. */
	static Actor straight(Actor source, double z, ZClass type, double angle, double vz, double speed, Actor owner, boolean check) {
		if (type == null) return null;
		if (z != Level.ON_FLOOR && z != Level.ON_CEILING) z -= source.floorClip;
		Actor m = Actor.create(source.level, type.replacement(), source.pos.x(), source.pos.y(), z, false);
		if (m == null) return null;
		spawnSound(m, source);
		m.target = owner == null ? source : owner;
		m.angle = angle;
		m.vel = Vec2.polar(angle, speed).at(vz);
		if (m.bSPECTRAL) m.SetFriendPlayer(m.target.player);
		return !check || launch(m, source.radius) ? m : null;
	}

	/** What A_SpawnProjectile and A_CustomMissile do. */
	static Actor project(Actor a, ZClass type, double height, double side, double angle, int flags, double pitch, Actor ref) {
		int aim = flags & 3;
		if (ref == null && aim != 2) {
			if ((flags & 8) != 0 && a.seeState != null && (a.health > 0 || !a.bISMONSTER)) a.SetState(a.seeState, false);
			return null;
		}
		if (type == null) return null;
		Vec3 pos = a.pos;
		Vec2 o = Vec2.polar(a.angle - 90, side);
		double bob = a.GetBobOffset(0);
		Actor m;
		if (aim == 1) m = toward(pos.plus(o.x(), o.y(), bob + height), a, ref, type, false, null);
		else if (aim == 2) {
			a.pos = pos.plus(o.x(), o.y(), 0);
			m = straight(a, pos.z() + bob + height, type, a.angle, 0, ((Actor) type.defaults()).speed, a, false);
			a.pos = pos;
			flags |= 16;
		} else {
			a.pos = pos.plus(o.x(), o.y(), height + bob - 32 + (a.player == null ? 0 : a.player.crouchoffset));
			m = toward(a.pos.plusZ(32), a, ref, type, false, null);
			a.pos = pos;
		}
		if (m == null) return null;
		double speed = m.vel.xy().length();
		if ((flags & 48) != 0) {
			int sign = (flags & 256) != 0 ? -1 : 1;
			if ((flags & 32) != 0) pitch += sign * pitchTo(m.vel.xy().length(), m.vel.z());
			speed = Math.abs(pinkvalley.script.Rt.cos(pitch) * m.speed);
			m.vel = m.vel.withZ(-sign * pinkvalley.script.Rt.sin(pitch) * m.speed);
		}
		if ((flags & 64) != 0) m.pitch = pitch;
		m.angle = (flags & 128) != 0 ? angle : m.angle + angle;
		m.VelFromAngle(speed, m.angle);
		boolean precise = (flags & 4) != 0;
		if (missile(a, precise)) {
			Actor owner = a;
			while (missile(owner, precise) && owner.target != null) owner = owner.target;
			m.target = owner;
			if (a.bSEEKERMISSILE && m.bSEEKERMISSILE) m.tracer = a.tracer;
		} else if (m.bSEEKERMISSILE) m.tracer = a.target;
		if (m.bSPECTRAL) {
			if (m.target != null) m.SetFriendPlayer(m.target.player);
			else m.friendPlayer = 0;
		}
		launch(m, a.radius);
		return m;
	}

	private static boolean missile(Actor a, boolean precise) { return a.bMISSILE || precise && ((Actor) a.zclass.defaults()).bMISSILE; }

	/** Turns a missile towards its prey. False when there is none any more. */
	static boolean seek(Actor a, double threshold, double max, boolean precise, boolean current) {
		Actor t = Actor.alive(a.tracer);
		if (t == null || !canSeek(a, t)) return false;
		if (!t.bSHOOTABLE) {
			a.tracer = null;
			return false;
		}
		double speed = current ? a.vel.length() : a.speed;
		if (speed == 0) return true;
		double d = Actor.turn(a.AngleTo(t, false) - a.angle), by = Math.abs(d);
		if (by > threshold) by = Math.min(by / 2, max);
		a.angle += d > 0 ? by : -by;
		boolean hugger = a.bFLOORHUGGER || a.bCEILINGHUGGER;
		if (precise) {
			double p = hugger ? 0 : pitchTo(Math.max(1, a.Distance2D(t)), t.pos.z() + (t.player != null ? t.viewHeight : t.height / 2) - a.center());
			a.Vel3DFromAngle(speed, a.angle, p);
		} else {
			a.VelFromAngle(speed, a.angle);
			if (!hugger && (a.top() < t.pos.z() || t.top() < a.pos.z())) a.vel = a.vel.withZ((t.center() - a.center()) / Math.max(1, a.Distance2D(t) / speed));
		}
		return true;
	}

	static boolean canSeek(Actor a, Actor t) { return !t.bCANTSEEK && !(a.bDONTSEEKINVISIBLE && (t.bSHADOW || t.bINVISIBLE || t.bMINVISIBLE || t.renderStyle == 0 || t.alpha == 0)); }
}
