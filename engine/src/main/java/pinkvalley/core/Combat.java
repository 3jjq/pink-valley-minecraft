package pinkvalley.core;

import java.util.Map;
import pinkvalley.script.Ref;
import pinkvalley.script.Rng;
import pinkvalley.script.Scripts;
import pinkvalley.script.State;
import pinkvalley.script.ZClass;

/** Damage, death, blood and pickups. Ported from GZDoom's p_interaction.cpp, p_mobj.cpp and p_map.cpp. */
final class Combat {
	private Combat() {}

	/** Damage flags (EDmgFlags). */
	static final int NO_ARMOR = 1, INFLICTOR_IS_PUFF = 2, THRUSTLESS = 4, FORCED = 8, NO_FACTOR = 16, PLAYERATTACK = 32, FOILINVUL = 64, FOILBUDDHA = 128, NO_PROTECT = 256,
		USEANGLE = 512, NO_PAIN = 1024, EXPLOSION = 2048, NO_ENHANCE = 4096;
	static final int TELEFRAG = 1000000;
	private static final int BUDDHA = 1 << 27, BUDDHA2 = 1 << 24, GOD = 1 << 1, GOD2 = 1 << 25, EXTREMELY_DEAD = 1 << 22;
	static final int DEAD = 1;

	// ---- damage ----

	static int damage(Actor victim, Actor inflictor, Actor source, int amount, String type, int flags, double angle) { return victim.DamageMobj(inflictor, source, amount, type, flags, angle); }

	/** What Actor.DamageMobj does unless a script replaces it. */
	static int hurt(Actor t, Actor inflictor, Actor source, int amount, String type, int flags, double angle) {
		boolean[] reported = {false};
		int real = apply(t, inflictor, source, amount, type, flags, angle, reported);
		if (real >= 0) react(t, inflictor, source, real, type, flags, amount);
		if (real > 0 && !reported[0]) Events.damaged(t, inflictor, source, real, type, flags, angle);
		return Math.max(0, real);
	}

	private static int apply(Actor t, Actor inflictor, Actor source, int raw, String type, int flags, double angle, boolean[] reported) {
		int damage = Math.max(0, raw);
		boolean telefrag = raw >= TELEFRAG, forced = (flags & FORCED) != 0, lax = !telefrag || t.bLAXTELEFRAGDMG;
		if (!t.bSHOOTABLE && !t.bVULNERABLE) return -1;
		String means = type;
		if (t.bSPECTRAL && !forced && !telefrag && (inflictor == null || !inflictor.bSPECTRAL)) return -1;
		if (t.health <= 0) {
			if (inflictor != null && type.equals("ice") && !inflictor.bICESHATTER) return -1;
			if (t.bICECORPSE) {
				t.tics = 1;
				t.bSHATTERING = true;
				t.vel = Vec3.ZERO;
			}
			return -1;
		}
		if (t == source && lax) damage = (int) (damage * t.selfDamageFactor);
		PlayerInfo p = t.player;
		if (t.bINVULNERABLE && !telefrag && !forced && p == null && (inflictor == null || !inflictor.bFOILINVUL && (flags & FOILINVUL) == 0)) return 0;
		if (inflictor != null && inflictor.bPIERCEARMOR) flags |= NO_ARMOR;
		if (t.bSTEALTH) {
			t.alpha = 1;
			t.visdir = -1;
		}
		if (t.bSKULLFLY) t.vel = Vec3.ZERO;
		if (!forced) {
			if (t.bDORMANT) return -1;
			if (lax) {
				if (p != null && damage > 1) damage = (int) (damage * t.level.skill.damage);
				if (inflictor != null) {
					if (inflictor.bSPECTRAL && !inflictor.bISPUFF) {
						if (p != null) {
							if (inflictor.friendPlayer > 0) return -1;
						} else if (t.bSPECTRAL && inflictor.friendPlayer == 0 && !t.IsHostile(inflictor)) return -1;
					}
					damage = inflictor.DoSpecialDamage(t, damage, type);
					if (damage < 0) return -1;
				}
				int before = damage;
				if (damage > 0 && source != null) {
					damage = (int) (damage * source.damageMultiply);
					if (damage > 0 && (flags & NO_ENHANCE) == 0) damage = modified(source, type, damage, false, inflictor, t, flags);
				}
				if (damage > 0 && (flags & NO_PROTECT) == 0) damage = modified(t, type, damage, true, inflictor, source, flags);
				if (damage > 0 && (flags & NO_FACTOR) == 0) damage = factored(t, type, damage);
				if (damage >= 0) damage = t.TakeSpecialDamage(inflictor, source, damage, type);
				if (damage == 0 && before > 0) return 0;
			}
			if (t.bNODAMAGE) damage = 0;
		}
		if (damage < 0) return -1;
		if (inflictor != null && inflictor != t && !t.bNOCLIP && !inflictor.bNODAMAGETHRUST && (flags & THRUSTLESS) == 0 && !t.bDONTTHRUST && (source == null || source.player == null || !source.bNODAMAGETHRUST))
			t.ApplyKickback(inflictor, source, damage, angle, type, flags);
		if (p != null && p.mo != null) {
			if ((p.cheats & (GOD2 | BUDDHA2)) != 0 || p.mo.bNODAMAGE) flags &= ~FORCED;
			if ((flags & FORCED) == 0) {
				if (!telefrag && (p.mo.bINVULNERABLE || (p.cheats & GOD) != 0) || (p.cheats & GOD2) != 0 || p.mo.bNODAMAGE) return 0;
				if ((flags & NO_ARMOR) == 0 && p.mo.inv != null) {
					int left = damage > 0 ? absorbed(p.mo, damage, type, inflictor, source, flags) : damage;
					if (!telefrag || p.mo.bLAXTELEFRAGDMG) damage = left;
					if (damage <= 0) return damage < 0 ? -1 : 0;
				}
			}
			p.health -= damage;
			t.health = p.mo.health -= damage;
			if (p.health <= 0) {
				int b = buddha(p);
				if ((flags & FORCED) != 0 || telefrag && b == 1) b = 0;
				if (b != 0) p.mo.health = t.health = p.health = 1;
				else p.health = 0;
			}
			p.lastDamageType = type;
			p.attacker = source;
			p.damagecount = Math.min(100, p.damagecount + damage);
		} else {
			if ((flags & (NO_ARMOR | FORCED)) == 0 && t.inv != null && damage > 0) {
				damage = absorbed(t, damage, type, inflictor, source, flags);
				if (damage <= 0) return damage < 0 ? -1 : 0;
			}
			t.health -= damage;
		}
		t.damageTypeReceived = type;
		if (t.health <= 0) {
			if ((flags & FORCED) == 0 && t.bBUDDHA && !telefrag && (inflictor == null || !inflictor.bFOILBUDDHA) && (flags & FOILBUDDHA) == 0) t.health = 1;
			else {
				t.special1 = damage;
				if (inflictor != null && !inflictor.deathType.equals("none")) type = inflictor.deathType;
				if (!type.equals("fire") || p == null || inflictor == null || t.health > -50 && damage > 25 || !inflictor.bSPECIALFIREDAMAGE) t.damageType = type;
				if (source != null && source.bSUMMONEDMONSTER && source.tracer != null && source.tracer.player != null && source.tracer.player.mo == source.tracer) source = source.tracer;
				reported[0] = true;
				Events.damaged(t, inflictor, source, Math.max(0, damage), type, flags, angle);
				t.Die(source, inflictor, flags, means);
			}
		}
		return Math.max(0, damage);
	}

	/** 0 = mortal, 1 = survives with one health, 2 = also telefrags. */
	static int buddha(PlayerInfo p) {
		if (p.playerstate == DEAD) return 0;
		if ((p.cheats & BUDDHA2) != 0) return 2;
		return (p.cheats & BUDDHA) != 0 || p.mo.bBUDDHA || p.mo.FindInventory(Scripts.current.find("powerbuddha"), true) != null ? 1 : 0;
	}

	static int modified(Actor a, String type, int damage, boolean passive, Actor inflictor, Actor source, int flags) {
		Ref r = new Ref(damage);
		for (Actor i = a.inv, next; i != null && !i.bDestroyed; i = next) {
			next = i.inv;
			i.ModifyDamage((int) r.v, type, r, passive, inflictor, source, flags);
		}
		return (int) r.v;
	}

	private static int absorbed(Actor a, int damage, String type, Actor inflictor, Actor source, int flags) {
		Ref r = new Ref(damage);
		for (Actor i = a.inv, next; i != null; i = next) {
			next = i.inv;
			i.AbsorbDamage((int) r.v, type, r, inflictor, source, flags);
		}
		return (int) r.v;
	}

	static int factored(Actor a, String type, int damage) {
		damage = (int) (damage * a.damageFactor);
		return damage > 0 ? factored(a.zclass, type, damage, damage) : damage;
	}

	/** Class factor for a damage type. Without one for the type, the one for "none" counts. */
	static int factored(ZClass c, String type, int damage, int otherwise) {
		Map<String, Double> m = c.info("damagefactors");
		if (m == null) return otherwise;
		Double f = m.get(type);
		if (f == null) f = m.get("none");
		return f == null ? otherwise : (int) (damage * f);
	}

	private static void react(Actor t, Actor inflictor, Actor source, int damage, String type, int flags, int original) {
		if (t.bDestroyed || t.health < 1) return;
		PlayerInfo p = t.player;
		if (p != null && p.mo != null && ((p.cheats & GOD2) != 0 || p.mo.bNOPAIN || (p.cheats & GOD) != 0 && damage < TELEFRAG)) return;
		State wound = t.zclass.findState("wound." + type, false);
		if (wound != null && t.health <= t.woundHealth) {
			t.SetState(wound, false);
			return;
		}
		boolean noPain = (flags & NO_PAIN) != 0 || t.bNOPAIN || inflictor != null && inflictor.bPAINLESS;
		boolean must = inflictor != null && inflictor.bFORCEPAIN, fake = (t.bALLOWPAIN || t.bNODAMAGE) && original > 0 || inflictor != null && inflictor.bCAUSEPAIN;
		boolean woken = damage > 0 || fake || must, justhit = false;
		if (!noPain && woken && !t.bSKULLFLY && (must || damage >= t.painThreshold)) {
			if (inflictor != null && !inflictor.painType.equals("none")) type = inflictor.painType;
			justhit = pain(t, type, must);
		}
		if (woken && p == null) t.reactionTime = 0;
		if (woken && source != null) {
			if (source == t.target || t.OkayToSwitchTarget(source)) {
				if (source != t.target) {
					if (t.lastEnemy == null || t.lastEnemy.player == null && t.tidToHate == 0 || t.lastEnemy.health <= 0) t.lastEnemy = t.target;
					t.target = source;
				}
				t.threshold = t.defThreshold;
				if (t.curState == t.spawnState && t.seeState != null) t.SetState(t.seeState, false);
			}
		}
		if (justhit && (t.target == source || t.target == null || !t.IsFriend(t.target))) t.bJUSTHIT = true;
	}

	private static boolean pain(Actor t, String type, boolean must) {
		Map<String, Integer> m = t.zclass.info("painchances");
		int chance = m != null && m.containsKey(type) ? m.get(type) : t.painChance;
		if (!must && Rng.get("damagemobj").next() >= chance) return false;
		if (type.equals("electric") && Rng.get("lightning").next() >= 96) {
			t.bBRIGHT = true;
			return false;
		}
		State s = t.zclass.findState("pain." + type, false);
		if (s != null) t.SetState(s, false);
		return true;
	}

	/** Health by healing items and scripts. */
	static boolean give(Actor a, int num, int max) {
		PlayerInfo p = a.player;
		if (a.health <= 0 || p != null && p.playerstate == DEAD) return false;
		num = Math.clamp(num, -65536, 65536);
		int most = p == null ? a.SpawnHealth() : max > 0 ? max + a.bonusHealth : p.mo.GetMaxHealth(true);
		if (num < 0) {
			num = most * -num / 100;
			if (a.health >= num) return false;
			a.health = num;
		} else {
			if (a.health >= most || num == 0 && p != null) return false;
			a.health = Math.min(most, a.health + num);
		}
		if (p != null) p.health = a.health;
		return true;
	}

	static void touch(Actor special, Actor toucher) {
		double dz = special.pos.z() - toucher.pos.z();
		if (dz > toucher.height || dz < Math.min(-32, -special.height) || toucher.health <= 0) return;
		special.Touch(toucher);
	}

	// ---- death ----

	static void die(Actor a, Actor source, Actor inflictor, int flags, String means) {
		for (Actor i = a.inv, next; i != null; i = next) {
			next = i.inv;
			i.OwnerDied();
		}
		if (a.bMISSILE) {
			explode(a, null, null, false, means);
			return;
		}
		if (source != null) a.target = source;
		Events.died(a, inflictor);
		a.bSHOOTABLE = a.bFLOAT = a.bSKULLFLY = false;
		if (!a.bDONTFALL) a.bNOGRAVITY = false;
		a.bDROPOFF = true;
		PlayerInfo p = a.player;
		if ((a.bISMONSTER || a.FindState("raise", false) != null || a.zclass.isA("playerpawn")) && !a.bDONTCORPSE) a.bCORPSE = true;
		a.bKILLED = true;
		a.height = a.GetDeathHeight();
		// 64 = THINGSPEC_NoDeathSpecial
		if (a.special != 0 && (!a.bSPECIAL || a.bISMONSTER) && (a.activationtype & 64) == 0) Specials.activateThing(a, source, true);
		if (a.CountsAsKill()) {
			a.level.killed_monsters++;
			if (source != null && source.player != null) source.player.killcount++;
			else Globals.players[0].killcount++;
		}
		if (p != null) {
			a.bSOLID = false;
			p.playerstate = DEAD;
			p.respawn_time = a.level.time + 35;
			a.DropWeapon();
			p.extralight = 0;
		}
		int gib = a.GetGibHealth();
		boolean extreme = (a.health < gib || inflictor != null && inflictor.bEXTREMEDEATH) && (inflictor == null || !inflictor.bNOEXTREMEDEATH);
		if (a.damageType.equals("extreme")) {
			extreme = true;
			a.damageType = "none";
		}
		State s = null;
		if (!a.damageType.equals("none")) {
			if (extreme) s = a.FindState("death.extreme." + a.damageType, true);
			if (s == null && (s = a.FindState("death." + a.damageType, true)) != null) extreme = false;
			if (s == null && a.damageType.equals("ice") && !a.bNOICEDEATH && (p != null || a.bISMONSTER) && (s = a.FindState("genericfreezedeath", false)) != null) extreme = false;
		}
		if (s == null) {
			if (!a.damageType.equals("massacre")) a.damageType = "none";
			if (extreme) s = a.FindState("death.extreme", true);
			if (s == null) {
				extreme = false;
				s = a.FindState("death", false);
			}
		}
		if (extreme) {
			if (p != null) p.cheats |= EXTREMELY_DEAD;
			else if (a.health >= gib) a.health = gib - 1;
		}
		if (s != null) {
			a.SetState(s, false);
			if (a.tics > 1) a.tics = Math.max(1, a.tics - (Rng.get("killmobj").next() & 3));
		} else if (p == null) a.Destroy();
	}

	/** What falls out of a dying monster. */
	static void unblock(Actor a, boolean drop) {
		if (a.bSTEALTH) {
			a.alpha = 1;
			a.visdir = 0;
		}
		a.bSOLID = false;
		if (!drop || a.zclass.isA("playerpawn")) return;
		for (DropItem d = a.zclass.info("drops"); d != null; d = d.next) {
			ZClass c = Scripts.current.find(d.name);
			if (c != null) a.A_DropItem(c, d.amount, d.probability);
		}
	}

	// ---- blood and puffs ----

	private static ZClass blood(Actor a, int kind) { return a.GetBloodType(kind); }

	private static Actor blood(Actor from, ZClass c, Vec3 pos) {
		Actor b = Actor.create(from.level, c, pos.x(), pos.y(), pos.z(), false);
		if (b != null && !b.bDONTTRANSLATE) b.translation = from.bloodTranslation;
		return b;
	}

	static Actor spawnBlood(Actor from, Vec3 pos, double dir, int damage) {
		ZClass c = blood(from, 0);
		pos = pos.plusZ(Rng.get("spawnblood").random2() / 64.0);
		Actor b = c == null ? null : blood(from, c, pos);
		if (b == null) return null;
		b.vel = b.vel.withZ(2);
		b.angle = dir;
		if (b.bPUFFGETSOWNER) b.target = from;
		b.tics = Math.max(1, b.tics - (Rng.get("spawnblood").next() & 3));
		// Weak hits start further into the animation.
		for (int skip = damage > 12 ? 0 : damage >= 9 ? 1 : 2; skip > 0; skip--) {
			State s = b.zclass.ownState(b.spawnState, skip);
			if (s == null) continue;
			b.SetState(s, false);
			break;
		}
		return b;
	}

	static void splatter(Actor from, Vec3 pos, boolean axe) {
		ZClass c = blood(from, axe ? 2 : 1);
		if (c == null) return;
		Rng r = Rng.get(axe ? "axesplatter" : "splatter");
		if (axe) {
			double x = (r.next() - 128) / 32.0, y = (r.next() - 128) / 32.0;
			Actor b = blood(from, c, pos.plus(x, y, 0));
			if (b != null) b.target = from;
			return;
		}
		Actor b = blood(from, c, pos);
		if (b == null) return;
		b.target = from;
		double x = r.random2() / 64.0, y = r.random2() / 64.0;
		b.vel = new Vec3(x, y, 3);
	}

	private static void ripperBlood(Actor missile, Actor bleeder) {
		ZClass c = blood(bleeder, 0);
		Rng r = Rng.get("ripperblood");
		double x = r.random2() / 16.0, y = r.random2() / 16.0, z = r.random2() / 16.0;
		if (c == null) return;
		Actor b = blood(bleeder, c, missile.pos.plus(x, y, z));
		if (b == null) return;
		if (b.bPUFFGETSOWNER) b.target = bleeder;
		b.vel = new Vec3(missile.vel.x() / 2, missile.vel.y() / 2, b.vel.z());
		b.tics += r.next() & 3;
	}

	/** Puff flags (EPuffFlags). */
	static final int PF_HITTHING = 1, PF_MELEERANGE = 2, PF_TEMPORARY = 4, PF_HITTHINGBLEED = 8, PF_NORANDOMZ = 16, PF_HITSKY = 32;

	static Actor puff(Actor source, ZClass type, Vec3 pos, double dir, int flags, Actor hit) {
		if (type == null) return null;
		Rng r = Rng.get("spawnpuff");
		if ((flags & PF_NORANDOMZ) == 0) pos = pos.plusZ(r.random2() / 64.0);
		Actor p = Actor.create(source.level, type.replacement(), pos.x(), pos.y(), pos.z(), false);
		if (p == null) return null;
		if (p.bRANDOMIZE && p.tics > 0) p.tics = Math.max(1, p.tics - (r.next() & 3));
		if (hit != null) pointers(p, hit);
		if (p.bPUFFGETSOWNER) p.target = source;
		p.damageSource = source;
		p.angle = dir + 180;
		p.bISPUFF = true;
		State s = (flags & PF_HITSKY) != 0 ? p.FindState("death.sky", true) : null;
		if (s == null && (flags & PF_HITTHING) == 0) s = p.FindState("crash", false);
		if (s == null && (flags & PF_HITTHINGBLEED) != 0) s = p.FindState("death.extreme", true);
		if (s == null && (flags & PF_MELEERANGE) != 0) s = p.meleeState;
		if (s != null) p.SetState(s, false);
		if ((flags & PF_TEMPORARY) == 0) {
			String sound = (flags & PF_HITTHING) != 0 && !p.seeSound.isEmpty() ? p.seeSound : p.attackSound;
			Sounds.play(p, sound, Sounds.BODY, 0, 1, Sounds.NORMAL, 0, 0);
		}
		return p;
	}

	private static void pointers(Actor a, Actor hit) {
		if (a.bHITTARGET) a.target = hit;
		if (a.bHITMASTER) a.master = hit;
		if (a.bHITTRACER) a.tracer = hit;
	}

	static void traceBleed(int damage, Actor victim, Actor from) {
		double dir = from.AngleTo(victim, false), dist = from.Distance2D(victim), pitch = -Math.toDegrees(Math.atan2(victim.center() - from.center(), dist));
		traceBleed(damage, new Vec3(victim.pos.x(), victim.pos.y(), victim.center()), victim, dir, pitch);
	}

	/** Blood on the wall behind somebody who was hit. */
	static void traceBleed(int damage, Vec3 pos, Actor a, double angle, double pitch) {
		if (a.bNOBLOOD || a.bNOBLOODDECALS || a.bINVULNERABLE || a.bDORMANT || a.player != null && (a.player.cheats & GOD) != 0) return;
		Rng r = Rng.get("tracebleed");
		String kind = "bloodsplat";
		int count = 1;
		double noise = 11.25 / 256;
		if (damage < 15) {
			if (damage <= 10 && r.next() < 160) return;
		} else if (damage < 25) {
			count = 2;
			noise *= 2;
		} else {
			noise *= 4;
			if (r.next() < 24) kind = "bloodsmear";
			else count = 3;
		}
		for (; count > 0; count--) {
			double d = angle + (r.next() - 128) * noise, p = pitch + (r.next() - 128) * noise;
			Trace t = new Trace(a.level, pos, a.curSector, Trace.direction(d, p), 172);
			t.walls = Line.BLOCK_EVERYTHING;
			t.ignore = a;
			if (t.run() && t.hit == Trace.WALL) Decals.spawn(a.level, kind, t, a.bloodColor);
		}
	}

	// ---- missiles ----

	static int missileDice(Actor a, int mask, int add) {
		if (a.damage < 0) return a.zclass.damageOf(a);
		return mask == 0 ? add * a.damage : ((Rng.get("missiledamage").next() & mask) + add) * a.damage;
	}

	static void slamDamage(Actor a, Actor victim) {
		int d = missileDice(a, 7, 1), dealt = damage(victim, a, a, d, "melee", 0, 0);
		traceBleed(dealt > 0 ? dealt : d, victim, a);
	}

	static void missileDamage(Actor m, Actor victim) {
		int d = m.bRIPPER ? missileDice(m, 3, 2) : missileDice(m, m.bSTRIFEDAMAGE ? 3 : 7, 1);
		if (d <= 0 && !m.bFORCEPAIN && !m.bCAUSEPAIN) {
			give(victim, -d, 0);
			return;
		}
		if (m.bRIPPER) Sounds.play(m, m.ripSound, Sounds.BODY, 0, 1, Sounds.IDLE, 0, 0);
		int dealt = damage(victim, m, m.target, d, m.damageType, 0, 0);
		if (d <= 0 || m.bBLOODLESSIMPACT || victim.bNOBLOOD || victim.bINVULNERABLE || victim.bDORMANT || victim.bREFLECTIVE) return;
		if (m.bRIPPER) ripperBlood(m, victim);
		else if (m.bBLOODSPLATTER && Rng.get("checkthing").next() < 192) splatter(victim, m.pos, false);
		traceBleed(dealt > 0 ? dealt : d, victim, m);
	}

	/** Whether a monster's missile may hurt another monster. */
	static boolean canHurt(Actor victim, Actor shooter) {
		if (victim.player != null || shooter.player != null) return true;
		if (victim.level.skill.noInfighting && !victim.bFORCEINFIGHTING) return !shooter.bSHOOTABLE || !victim.bISMONSTER || victim.IsHostile(shooter) || victim.tid != 0 && shooter.tidToHate == victim.tid;
		if (victim.IsFriend(shooter)) return shooter.bHARMFRIENDS;
		if (victim.tidToHate != 0 && victim.tidToHate == shooter.tidToHate) return false;
		return !immune(victim, shooter) || victim.IsHostile(shooter) || victim.tid != 0 && shooter.tidToHate == victim.tid;
	}

	/** Monsters are not hurt by missiles of their own kind. */
	private static boolean immune(Actor t, Actor source) {
		int g = group(t), h = group(source);
		return (g != -1 || t == source) && (g == 0 ? t.GetSpecies().equals(source.GetSpecies()) && !t.bDOHARMSPECIES : g == h);
	}

	private static int group(Actor a) {
		Integer g = a.zclass.info("projectilegroup");
		return g == null ? 0 : g;
	}

	static void poison(Actor t, Actor by, Actor source, Actor d) {
		if (t.bINVULNERABLE && !by.bPOISONALWAYS && (t.player != null || !by.bFOILINVUL)) return;
		t.poisoner = source;
		t.poisonDamageTypeReceived = d.poisonDamageType;
		t.poisonPeriodReceived = d.poisonPeriod;
		t.poisonDamageReceived = d.poisonDamage + (by.bADDITIVEPOISONDAMAGE ? t.poisonDamageReceived : 0);
		t.poisonDurationReceived = d.poisonDuration + (by.bADDITIVEPOISONDURATION ? t.poisonDurationReceived : 0);
	}

	static boolean ripLevel(Actor victim, Actor missile) {
		return (victim.ripLevelMin <= 0 || missile.ripperLevel >= victim.ripLevelMin) && (victim.ripLevelMax <= 0 || missile.ripperLevel <= victim.ripLevelMax);
	}

	static void explode(Actor m, Line line, Actor hit, boolean sky, String type) {
		if (m.bEXPLOCOUNT && ++m.threshold < m.defThreshold) return;
		m.vel = Vec3.ZERO;
		m.bSHOOTABLE = false;
		State s = null;
		if (hit != null) {
			pointers(m, hit);
			if (hit.bSHOOTABLE || hit.bCORPSE || hit.bKILLED) {
				if (hit.bNOBLOOD) s = m.FindState("crash", false);
				if (s == null) s = m.FindState("death.extreme", false);
			}
		}
		if (s == null) s = m.FindState("death." + type, false);
		if (sky) {
			if (!m.bSKYEXPLODE) {
				m.Destroy();
				return;
			}
			s = m.FindState("death.sky", false);
		}
		if (line != null) Decals.missile(m, line);
		Sounds.play(m, m.deathSound, Sounds.VOICE, 0, 1, m.bFULLVOLDEATH ? Sounds.NONE : Sounds.NORMAL, 0, 0);
		m.SetState(s, false);
		if (m.bDestroyed) return;
		if (m.bDEHEXPLOSION) {
			m.renderStyle = Styles.number("add");
			m.alpha = 1;
		}
		if (m.bRANDOMIZE) m.tics = Math.max(1, m.tics - (Rng.get("explodemissile").next() & 3));
		m.bMISSILE = false;
	}

	static boolean reflect(Actor m, Actor by) {
		if (!by.bREFLECTIVE) return false;
		if (!by.bTHRUREFLECT) {
			double a = by.AngleTo(m, false);
			if (m.bDONTREFLECT) return false;
			Rng r = Rng.get("reflect");
			if (by.bSHIELDREFLECT) {
				if (m.bNOSHIELDREFLECT || Math.abs(Actor.turn(a - by.angle)) > 45) return false;
				a += r.next() < 128 ? 45 : -45;
			} else if (by.bDEFLECT) a += r.next() < 128 ? 45 : -45;
			else a += r.next() % 16 - 8;
			Actor t = m.target != null ? m.target : by.target;
			if (t != null && by.bAIMREFLECT) m.vel = t.pos.plusZ(t.height * 0.5).minus(m.pos).unit().times(m.speed);
			else if (by.bMIRRORREFLECT) {
				m.angle += 180;
				m.vel = m.vel.times(-0.5);
			} else {
				m.angle = a;
				m.VelFromAngle(m.speed * 0.5, a);
				m.vel = m.vel.withZ(m.vel.z() * -0.5);
			}
		}
		if (m.bSEEKERMISSILE) m.tracer = m.target;
		m.target = by;
		return true;
	}

	static void pushSound(Actor a) { if (!Sounds.playing(a, Sounds.BODY, a.pushSound)) Sounds.play(a, a.pushSound, Sounds.BODY, 0, 1, Sounds.NORMAL, 0, 0); }

	// ---- crushing ----

	private static void flatten(Actor a) {
		a.unlink();
		a.bSOLID = false;
		a.bDONTGIB = true;
		a.height = a.radius = 0;
		a.vel = Vec3.ZERO;
		a.link();
	}

	/** Squeezes an actor that has no room left. True when it is still in the way. */
	static boolean grind(Actor a, boolean items) {
		if (a.bCORPSE && !a.bDONTGIB && a.health <= 0) {
			State s = a.FindState("crush", false);
			boolean generic = s == null && !a.bNOBLOOD && a.player == null;
			if (generic) s = a.FindState("genericcrush", false);
			if (s != null && !a.bICECORPSE) {
				flatten(a);
				a.SetState(s, false);
				if (generic && !a.bDestroyed) {
					Sounds.play(a, "misc/fallingsplat", Sounds.BODY, 0, 1, Sounds.IDLE, 0, 0);
					a.translation = a.bloodTranslation;
				}
				return false;
			}
			if (!a.bNOBLOOD) {
				ZClass c = Scripts.current.find("realgibs");
				Actor g = c == null ? null : Actor.Spawn(c, a.pos, 1);
				if (g == null) {
					flatten(a);
					return false;
				}
				g.renderStyle = a.renderStyle;
				g.alpha = a.alpha;
				g.translation = a.bloodTranslation;
				flatten(g);
				Sounds.play(a, "misc/fallingsplat", Sounds.BODY, 0, 1, Sounds.IDLE, 0, 0);
			}
			if (a.bICECORPSE) {
				a.tics = 1;
				a.vel = Vec3.ZERO;
			} else if (a.player != null) a.bNOCLIP = a.bDONTGIB = a.bINVISIBLE = true;
			else a.Destroy();
			return false;
		}
		if (a.bTOUCHY && (a.bARMED || a.sentient())) {
			a.bARMED = false;
			damage(a, null, null, a.health, "crush", FORCED, 0);
			return true;
		}
		return a.bSOLID && !a.bNOCLIP && a.bSHOOTABLE;
	}

	// ---- sleeping and rising ----

	static void deactivate(Actor a, Actor by) {
		if (!a.bISMONSTER || a.health <= 0 && !a.bICECORPSE || a.bDORMANT) return;
		a.bDORMANT = true;
		State s = a.FindState("inactive", false);
		if (s != null) a.SetState(s, false);
		else a.tics = -1;
	}

	static void activate(Actor a) {
		if (!a.bISMONSTER || a.health <= 0 && !a.bICECORPSE || !a.bDORMANT) return;
		a.bDORMANT = false;
		State s = a.FindState("active", false);
		if (s != null) a.SetState(s, false);
		else a.tics = 1;
	}

	/** Makes a corpse a living monster again. The caller sets its state. */
	static void revive(Actor a) {
		Actor d = (Actor) a.zclass.defaults();
		a.unlink();
		try {
			for (java.lang.reflect.Field f : ActorData.class.getFields()) if (f.getType() == boolean.class && f.getDeclaringClass() == ActorData.class) f.setBoolean(a, f.getBoolean(d));
		} catch (IllegalAccessException e) {
			throw new IllegalStateException(e);
		}
		a.link();
		a.damageType = d.damageType;
		a.health = a.SpawnHealth();
		a.target = a.lastEnemy = null;
		a.poisoner = null;
		a.poisonDamageReceived = a.poisonDurationReceived = 0;
		if (a.CountsAsKill()) a.level.total_monsters++;
	}

	// ---- noise ----

	/** Wakes everybody who can hear a noise. Lines that block sound stop it at the second one. */
	static void noise(Actor emitter, Actor target, boolean splash, double max) {
		if (emitter == null) return;
		Globals.validcount++;
		java.util.ArrayList<Sector> list = new java.util.ArrayList<>();
		java.util.ArrayList<Integer> blocks = new java.util.ArrayList<>();
		mark(emitter.curSector, target, splash, emitter, 0, max, list, blocks);
		for (int i = 0; i < list.size(); i++) {
			Sector s = list.get(i);
			int n = blocks.get(i);
			for (Line l : s.lines) {
				if (l.portalType == 2 && l.portalTarget != null) mark(l.portalTarget.front.sector, target, splash, emitter, n, max, list, blocks);
				if (l.back == null || !l.is(Line.TWO_SIDED) || l.front.sector == l.back.sector) continue;
				Sector o = l.front.sector == s ? l.back.sector : l.front.sector;
				if (shut(s.floorplane, o.ceilingplane, l) || shut(o.floorplane, s.ceilingplane, l) || shut(o.floorplane, o.ceilingplane, l)) continue;
				if (!l.is(Line.BLOCK_SOUND)) mark(o, target, splash, emitter, n, max, list, blocks);
				else if (n == 0) mark(o, target, splash, emitter, 1, max, list, blocks);
			}
		}
	}

	private static boolean shut(Plane floor, Plane ceiling, Line l) { return floor.z(l.v1.x, l.v1.y) >= ceiling.z(l.v1.x, l.v1.y) && floor.z(l.v2.x, l.v2.y) >= ceiling.z(l.v2.x, l.v2.y); }

	private static void mark(Sector s, Actor target, boolean splash, Actor emitter, int blocks, double max, java.util.List<Sector> list, java.util.List<Integer> counts) {
		if (s.validcount == Globals.validcount && s.soundtraversed <= blocks + 1) return;
		s.validcount = Globals.validcount;
		s.soundtraversed = blocks + 1;
		s.soundtarget = target;
		for (Actor a : s.touching) if (a.curSector == s && a != target && (!splash || !a.bNOSPLASHALERT) && (max == 0 || a.Distance2D(emitter) <= max)) a.lastHeard = target;
		list.add(s);
		counts.add(blocks);
	}
}
