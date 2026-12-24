package pinkvalley.core;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import pinkvalley.script.Rng;
import pinkvalley.script.Scripts;
import pinkvalley.script.ZClass;

/** Line specials: the actions that lines, things and scripts trigger. Ported from GZDoom's p_lnspec.cpp and p_spec.cpp; only those the maps use. */
public final class Specials {
	private Specials() {}

	private static final Map<String, Integer> NUMBERS = new HashMap<>();
	static {
		for (String l : Scripts.resource("specials.txt").split("\n")) {
			String[] p = l.split(" ");
			NUMBERS.put(p[0].toLowerCase(Locale.ROOT), Integer.parseInt(p[1]));
		}
	}
	private static final Rng TELEPORT = Rng.get("Teleport"), PLAYER_TELEPORT = Rng.get("PlayerTeleport");
	private static final int DOOR_RAISE = 12, PLAT_DOWN = 62, TELEPORT_FOG = 70, TELEPORT_NOFOG = 71, PLAT_DOWN_LIP = 206, TELEPORT_LINE = 215;

	public static Integer number(String name) { return NUMBERS.get(name); }

	/** A crossing that only lines marked for any crossing react to. */
	static final int ANY_CROSS = Line.ANY_CROSS;

	// ---- who may trigger what ----

	private static boolean allowed(Line l, Actor a, int side, int how) {
		if (l.is(Line.FIRST_SIDE_ONLY) && side == 1 || l.special == 0) return false;
		int on = l.activation;
		if ((how & (Line.CROSS | Line.MONSTER_CROSS)) != 0 && (on & Line.WALKING) != 0 && a.pos.z() > a.floorZ && !a.bONMOBJ) return false;
		if ((on & Line.USE_THROUGH) != 0) on |= Line.USE;
		else if (l.special == TELEPORT_FOG && (on & Line.CROSS) != 0 && how == Line.MISSILE_CROSS && a.bMISSILE) on |= Line.MISSILE_CROSS;
		if ((on & Line.ANY_CROSS) != 0) on |= Line.CROSS | Line.MONSTER_CROSS;
		if (how == Line.USE && (on & Line.MONSTER_USE) != 0 && a.player == null && a.bCANUSEWALLS) return true;
		if (how == Line.PUSH && (on & Line.MONSTER_PUSH) != 0 && a.player == null && a.bCANPUSHWALLS) return true;
		if ((on & how) == 0 && (how != Line.MONSTER_CROSS || on != Line.CROSS)) return false;
		if (how == Line.ANY_CROSS && (on & how) != 0) return true;
		if (a.player == null && !a.bMISSILE && !l.is(Line.MONSTERS_CAN_ACTIVATE) && (how != Line.MONSTER_CROSS || (on & Line.MONSTER_CROSS) == 0)) {
			if ((how == Line.USE || how == Line.PUSH) && l.is(Line.SECRET)) return false;
			boolean teleport = l.special == TELEPORT_FOG || l.special == TELEPORT_NOFOG, door = l.special == DOOR_RAISE && l.args[1] < 64;
			return switch (how) {
				case Line.USE, Line.PUSH -> teleport || door && l.args[0] == 0;
				case Line.MONSTER_CROSS -> teleport || door || l.special == TELEPORT_LINE || l.special == PLAT_DOWN || l.special == PLAT_DOWN_LIP;
				default -> true;
			};
		}
		return how != Line.MONSTER_CROSS || (on & Line.MONSTER_CROSS) != 0 || l.is(Line.MONSTERS_CAN_ACTIVATE);
	}

	/** No line that can be used has a switch texture in this mod, so there are no buttons to flip. */
	static boolean activate(Line l, Actor a, int side, int how) {
		if (!allowed(l, a, side, how)) return false;
		int s = l.special;
		if (l.lock > 0 && !unlocked(a, l.lock, s != 7 && s != 8 && (s < 11 || s > 14))) return false;
		if (run(s, l, a, side == 1, l.args[0], l.args[1], l.args[2], l.args[3], l.args[4]) != 0 && !l.is(Line.REPEAT)) l.special = 0;
		return true;
	}

	private static boolean unlocked(Actor a, int lock, boolean remote) {
		String[] colors = {"red", "blue", "yellow"};
		String text = Messages.localize("$TXT_DOES_NOT_WORK");
		if (lock <= colors.length) {
			String key = colors[lock - 1] + "card";
			for (Actor i = a.inv; i != null; i = i.inv) if (i.zclass.isA(key) || i.GetSpecies().equalsIgnoreCase(key)) return true;
			text = "You need a " + colors[lock - 1] + " card to " + (remote ? "activate this object" : "open this door");
		}
		if (a.CheckLocalView(-1)) {
			Messages.add(Messages.Place.PICKUP, text);
			Sounds.play(a, Sounds.out.exists("*keytry") ? "*keytry" : "misc/keytry", Sounds.VOICE, 0, 1, Sounds.NORMAL, 0, 0);
		}
		return false;
	}

	private static final int THING_ACTS = 1, THING_TARGETS = 2, TRIGGER_TARGETS = 4, CLEAR = 32, ACTIVATE = 256, DEACTIVATE = 512, SWITCH = 1024;

	static boolean activateThing(Actor t, Actor by, boolean death) {
		boolean done = false;
		if ((t.activationtype & THING_TARGETS) != 0) t.target = by;
		if ((t.activationtype & TRIGGER_TARGETS) != 0 && by != null) by.target = t;
		if (!death && (t.activationtype & (ACTIVATE | DEACTIVATE | SWITCH)) != 0) {
			if ((t.activationtype & (ACTIVATE | DEACTIVATE)) == 0) t.activationtype |= ACTIVATE;
			wake(t, by, (t.activationtype & ACTIVATE) != 0);
			done = true;
		}
		if (t.special == 0) return done;
		done = run(t.special, null, (t.activationtype & THING_ACTS) != 0 ? t : by, false, t.args[0], t.args[1], t.args[2], t.args[3], t.args[4]) != 0;
		if (death || (t.activationtype & CLEAR) != 0 && done) t.special = 0;
		return done;
	}

	private static void wake(Actor t, Actor by, boolean on) {
		int now = on ? ACTIVATE : DEACTIVATE;
		if ((t.activationtype & now) != 0) {
			t.activationtype &= ~now;
			if ((t.activationtype & SWITCH) != 0) t.activationtype |= on ? DEACTIVATE : ACTIVATE;
		}
		if (on) t.Activate(by);
		else t.Deactivate(by);
	}

	/** Sector actions; no map of the mod has any. */
	static void sectorChanged(Actor a, Sector old) {}

	// ---- the actions ----

	private static double speed(int n) { return n / 8.0; }
	private static int crush(int n) { return n > 0 ? n : -1; }
	private static double angle(int n) { return n * (360 / 256.0); }

	/** For every actor with a number, or for the one who triggered it when the number is 0. */
	private static boolean each(Level v, int tid, Actor by, Consumer<Actor> f) {
		List<Actor> l = tid != 0 ? v.withTid(tid) : by == null ? List.of() : List.of(by);
		for (Actor a : l) if (!a.bDestroyed) f.accept(a);
		return !l.isEmpty();
	}

	/** Runs an action. "by" may be null. Not 0 means it did something. */
	public static int run(int special, Line line, Actor by, boolean back, int a, int b, int c, int d, int e) { return act(Globals.level, special, line, by, back, a, b, c, d, e) ? 1 : 0; }

	private static boolean act(Level v, int special, Line line, Actor by, boolean back, int a, int b, int c, int d, int e) {
		switch (special) {
			case 0: return false;
			case 8:
				for (Poly p : v.polys) if (p.tag == a) return p.slide(speed(b), angle(c), e, d);
				return false;
			case 15:
				v.autosave = true;
				return true;
			case 19: return each(v, a, by, t -> {
				t.vel = Vec3.ZERO;
				if (t.player != null) t.player.vel = Vec2.ZERO;
			});
			case 20: return floor(v, Movers.FloorKind.LOWER_BY, line, a, b, c, -1, d);
			case 21: return floor(v, Movers.FloorKind.LOWER_TO_LOWEST, line, a, b, 0, -1, c);
			case 22: return floor(v, Movers.FloorKind.LOWER_TO_NEAREST, line, a, b, 0, -1, c);
			case 23: return floor(v, Movers.FloorKind.RAISE_BY, line, a, b, c, crush(e), d);
			case 24: return floor(v, Movers.FloorKind.RAISE_TO_HIGHEST, line, a, b, 0, crush(d), c);
			case 25: return floor(v, Movers.FloorKind.RAISE_TO_NEAREST, line, a, b, 0, crush(d), c);
			case 238: return floor(v, Movers.FloorKind.RAISE_TO_LOWEST_CEILING, line, a, b, 0, crush(d), c);
			case 66: return floor(v, Movers.FloorKind.LOWER_INSTANT, line, a, 0, c * 8, -1, d);
			case 40: return Movers.ceiling(v, line, a, speed(b), -c, crush(e));
			case 41: return Movers.ceiling(v, line, a, speed(b), c, crush(e));
			case 247: return Movers.elevatorDown(v, line, a, speed(b));
			case 54:
				if (a == 0) return false;
				for (Sector s : Movers.tagged(v, a, null)) s.flags = (s.flags | b & ~(Sector.SECRET | Sector.SECRET_FOUND)) & ~(c & ~(Sector.SECRET | Sector.SECRET_FOUND));
				return true;
			case 55: return blocking(v, a, b, c);
			case TELEPORT_FOG: return Teleport.toSpot(v, a, b, line, back, by, Teleport.DEST_FOG | (c == 0 ? Teleport.SOURCE_FOG : 0));
			case TELEPORT_NOFOG: {
				int f = b == 0 ? Teleport.KEEP_ANGLE : 0;
				if (line != null && (b == 2 || b == 3)) f = Teleport.KEEP_ANGLE | (b == 2 ? Teleport.ROTATE_BOOM : Teleport.ROTATE_BOOM_INVERSE);
				return Teleport.toSpot(v, a, c, line, back, by, f | (d != 0 ? Teleport.KEEP_HEIGHT : 0));
			}
			case 76: {
				boolean any = false;
				if (a != 0 && b != 0) for (Actor t : v.withTid(a)) any |= Teleport.toSpot(v, b, 0, null, false, t, c != 0 ? Teleport.DEST_FOG | Teleport.SOURCE_FOG : Teleport.KEEP_ANGLE);
				return any;
			}
			case TELEPORT_LINE: return Teleport.toLine(v, line, back, by, b, c != 0);
			case 80: return b == 0 && v.acs != null && v.acs.start(a, by, line, back, false, c, d, e);
			case 81, 82:
				if (v.acs != null) v.acs.stop(a, special == 82);
				return true;
			case 112:
				for (Sector s : Movers.tagged(v, a, null)) Sector.SetLightLevel(s, b);
				return true;
			case 100, 101, 121, 156, 160, 181, 182: return false;
			case 117: return true;
			case 119:
				damage(v, a, by, b, type(c));
				return true;
			case 127: {
				Consumer<Actor> f = t -> {
					t.special = b;
					t.args[0] = c;
					t.args[1] = d;
					t.args[2] = e;
				};
				each(v, a, by, f);
				return true;
			}
			case 128: {
				double z = c != 0 ? -b / 4.0 : b / 4.0;
				return each(v, a, by, t -> t.vel = t.vel.withZ(d != 0 ? t.vel.z() + z : z)) || a != 0;
			}
			case 130, 131: return each(v, a, by, t -> wake(t, by, special == 130));
			case 132:
				each(v, a, by, t -> {
					if (t.player != null && t.player.mo == t || t.owner != null) return;
					t.ClearCounters();
					t.Destroy();
				});
				return true;
			case 133:
				destroy(v, by, a, b != 0, c);
				return true;
			case 137: return spawn(v, a, by, b, angle(c), d);
			case 140:
				// The number is the text's place in the script, never negative, and Doom has no such platform sound: silence.
				for (Sector s : Movers.tagged(v, a, null)) s.seqtype = b;
				return a != 0;
			case 157:
				switch (a) {
					case 0 -> v.fogDensity = b >> 1;
					case 1 -> v.outsideFogDensity = b >> 1;
					case 2 -> v.skyFog = b;
					default -> { return false; }
				}
				return true;
			case 177:
				hate(v, by, a, b, c);
				return true;
			case 212:
				for (Sector s : Movers.tagged(v, a, null)) s.lightColor = (b & 255) << 16 | (c & 255) << 8 | d & 255;
				return true;
			case 213:
				for (Sector s : Movers.tagged(v, a, null)) s.fadeColor = (b & 255) << 16 | (c & 255) << 8 | d & 255;
				return true;
			case 214:
				for (Sector s : Movers.tagged(v, a, null)) {
					boolean old = d <= 0;
					s.damageamount = (short) b;
					s.damagetype = type(c);
					s.damageinterval = old ? b < 50 ? 32 : 1 : d;
					s.leakydamage = old ? b < 20 ? 0 : b < 50 ? 5 : 256 : e;
				}
				return true;
			case 221:
				if (a == 0) return false;
				Movers.scrollWalls(v, Math.abs(a), a < 0, (b - c) / 64.0, (e - d) / 64.0);
				return true;
			case 223: {
				double x = b / 32.0, y = c / 32.0;
				boolean look = d == 0 || d == 2, carry = d > 0;
				Movers.scrollFloor(v, a, false, look ? -x : 0, look ? y : 0);
				Movers.scrollFloor(v, a, true, carry ? x : 0, carry ? y : 0);
				return true;
			}
			case 243, 244:
				v.exit(special == 244, a);
				return true;
			case 248:
				if (by == null) return false;
				if (b == 0 || by.player == null) Combat.give(by, a, 0);
				else {
					int max = b == 1 ? Globals.deh.MaxSoulsphere : b;
					if (by.health < max) by.player.health = by.health = Math.min(max, by.health + a);
				}
				return true;
			default:
				v.problem("line special " + special + " is not supported");
				return false;
		}
	}

	private static boolean floor(Level v, Movers.FloorKind kind, Line line, int tag, int speed, int height, int crush, int change) {
		if (change != 0) v.problem("floor special with a texture change");
		return Movers.floor(v, kind, line, tag, speed(speed), height, crush);
	}

	private static final int[] BLOCKS = {Line.BLOCKING, Line.BLOCK_MONSTERS, Line.BLOCK_PLAYERS, Line.BLOCK_FLOATERS, Line.BLOCK_PROJECTILE, Line.BLOCK_EVERYTHING, Line.RAILING, Line.BLOCK_USE, Line.BLOCK_SIGHT,
		Line.BLOCK_HITSCAN, Line.BLOCK_SOUND, Line.BLOCK_LAND_MONSTERS};

	private static boolean blocking(Level v, int id, int set, int clear) {
		if (id == 0) return false;
		int on = 0, off = 0;
		for (int i = 0; i < BLOCKS.length; i++) {
			if ((set & 1 << i) != 0) on |= BLOCKS[i];
			if ((clear & 1 << i) != 0) off |= BLOCKS[i];
		}
		for (Line l : v.map.lines) if (l.hasId(id)) l.flags = l.flags & ~off | on;
		return true;
	}

	private static String type(int n) {
		return switch (n) {
			case 9 -> "bfgsplash";
			case 12 -> "drowning";
			case 13 -> "slime";
			case 14 -> "fire";
			case 15 -> "crush";
			case 16 -> "telefrag";
			case 17 -> "falling";
			case 18 -> "suicide";
			case 20 -> "exit";
			case 22 -> "melee";
			case 23 -> "railgun";
			case 24 -> "ice";
			case 25 -> "disintegrate";
			case 26 -> "poison";
			case 27 -> "electric";
			case 1000 -> "massacre";
			default -> "none";
		};
	}

	private static void damage(Level v, int tid, Actor by, int amount, String type) {
		each(v, tid, by, t -> {
			if (!t.bSHOOTABLE) return;
			if (amount > 0) Combat.damage(t, null, by, amount, type, 0, 0);
			else if (t.health < t.SpawnHealth()) {
				t.health = Math.min(t.health - amount, t.SpawnHealth());
				if (t.player != null) t.player.health = t.health;
			}
		});
	}

	/** Without a number and a tag it kills every monster. */
	private static void destroy(Level v, Actor by, int tid, boolean extreme, int tag) {
		if (tid == 0 && tag == 0) {
			for (Actor t : v.actors()) if (!t.bDestroyed && !t.bDORMANT && t.bISMONSTER) massacre(t);
			return;
		}
		for (Actor t : tid == 0 ? v.actors() : v.withTid(tid))
			if (!t.bDestroyed && t.bSHOOTABLE && (tag == 0 || t.curSector.hasTag(tag))) Combat.damage(t, null, by, extreme ? Combat.TELEFRAG : t.health, "none", 0, 0);
	}

	private static void massacre(Actor t) {
		if (t.health <= 0) return;
		boolean shootable = t.bSHOOTABLE, invulnerable = t.bINVULNERABLE;
		t.bSHOOTABLE = true;
		t.bINVULNERABLE = false;
		int before;
		do {
			before = t.health;
			Combat.damage(t, null, null, Combat.TELEFRAG, "massacre", 0, 0);
		} while (t.health != before && t.health > 0);
		if (t.health <= 0) return;
		t.bSHOOTABLE = shootable;
		t.bINVULNERABLE = invulnerable;
	}

	private static boolean spawn(Level v, int tid, Actor by, int type, double angle, int newTid) {
		ZClass c = Scripts.current.spawnIds.get(type);
		if (c == null) {
			v.problem("nothing has the spawn number " + type);
			return false;
		}
		boolean[] any = new boolean[1];
		each(v, tid, by, spot -> any[0] |= spawn(c, spot.pos, angle, newTid, false));
		return any[0];
	}

	/** Puts something at a place if it fits there. */
	static boolean spawn(ZClass c, Vec3 pos, double angle, int tid, boolean force) {
		Actor n = Actor.Spawn(c, pos, 1);
		boolean pass = n.bCANPASS;
		n.bCANPASS = true;
		if (!force && !Move.fits(n)) {
			n.ClearCounters();
			n.Destroy();
			return false;
		}
		n.angle = angle;
		if (n.bSPECIAL) n.bDROPPED = true;
		n.ChangeTid(tid);
		n.bCANPASS = pass;
		return true;
	}

	private static boolean hateable(Actor a) { return a.bSHOOTABLE && a.health > 0 && !a.bDORMANT; }

	private static void hate(Level v, Actor by, int tid, int enemy, int mode) {
		List<Actor> enemies = v.withTid(enemy).stream().filter(Specials::hateable).toList();
		int[] n = {0};
		if (tid == 0 && by != null && by.player != null) return;
		each(v, tid, by, h -> {
			if (tid != 0 && (h.health <= 0 || !h.bSHOOTABLE) || h.seeState == null) return;
			if (mode != 0) {
				h.tidToHate = enemy;
				h.lastLookActor = null;
				if (enemy != 0) {
					if (h.target != null && h.target.tid != enemy) h.target = null;
					if (h.lastEnemy != null && h.lastEnemy.tid != enemy) h.lastEnemy = null;
				}
			}
			h.bNOSIGHTCHECK = mode == 2 || mode == 4 || mode == 6;
			h.bHUNTPLAYERS = mode == 3 || mode == 4;
			h.bNOHATEPLAYERS = mode == 5 || mode == 6;
			Actor e = enemy == 0 ? by : enemies.isEmpty() ? null : enemies.get(mode != 0 ? ++n[0] % enemies.size() : 0);
			if (e == null || e == h || mode != 0 && (h.goal == null || h.target == h.goal)) return;
			if (h.target != null) h.lastEnemy = h.target;
			h.target = e;
			if (!h.bDORMANT && h.health > 0) h.SetState(h.seeState, false);
		});
	}

	// ---- places to go to ----

	static Actor destination(Level v, int tid, int tag, boolean player) {
		if (tid == 0) {
			if (tag != 0) for (Sector s : Movers.tagged(v, tag, null)) for (Actor a : v.actors()) if (a.zclass.isA("teleportdest") && a.curSector == s) return a;
			return null;
		}
		List<Actor> all = v.withTid(tid), fit = all.stream().filter(a -> a.zclass.isA("teleportdest") && (tag == 0 || a.curSector.hasTag(tag))).toList();
		if (fit.size() == 1) return fit.getFirst();
		if (!fit.isEmpty()) return fit.get((player ? PLAYER_TELEPORT : TELEPORT).next() % fit.size());
		if (tag != 0) return null;
		for (Actor a : all) if (a.zclass.isA("mapspot")) return a;
		for (Actor a : all) if (!a.bSOLID) return a;
		return null;
	}
}
