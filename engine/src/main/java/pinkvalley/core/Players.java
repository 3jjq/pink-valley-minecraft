package pinkvalley.core;

import pinkvalley.script.Scripts;
import pinkvalley.script.State;
import pinkvalley.script.ZClass;

/** The player: starting, acting and using things. Ported from GZDoom's p_user.cpp, p_mobj.cpp and g_game.cpp. */
public final class Players {
	private Players() {}

	private static final int USE = 1 << 1, RELOAD = 1 << 6, ZOOM = 1 << 7, USER1 = 1 << 21;
	private static final int GOD = 1 << 1, GOD2 = 1 << 25;

	/** Puts the player into a level. "old" is the pawn of the level before, or null for a fresh start. */
	public static Actor spawn(Level level, String type, MapThing at, Actor old) {
		PlayerInfo p = Globals.players[0];
		if (p == null) {
			p = Globals.players[0] = new PlayerInfo(0);
			Globals.playeringame[0] = true;
		}
		ZClass c = Scripts.current.get(type);
		boolean fresh = old == null || old.player != p || p.playerstate != 0;
		Actor a = fresh ? Actor.create(level, c, at.x, at.y, Level.ON_FLOOR, false) : old;
		if (!fresh) arrive(level, a, at);
		a.friendPlayer = 1;
		a.player = p;
		p.mo = a;
		p.cls = c;
		if (fresh) {
			PlayerInfo n = new PlayerInfo(0);
			n.killcount = p.killcount;
			n.itemcount = p.itemcount;
			n.secretcount = p.secretcount;
			n.logText = p.logText;
			n.mo = a;
			n.cls = c;
			a.player = p = Globals.players[0] = n;
			p.health = a.health;
			p.original_oldbuttons = p.oldbuttons = ~0;
			p.attackdown = p.usedown = true;
			WeaponSlots.SetupWeaponSlots(a);
			a.GiveDefaultInventory();
			p.readyWeapon = p.pendingWeapon;
		} else {
			WeaponSlots.SetupWeaponSlots(a);
		}
		a.angle = a.prevAngle = at.angle;
		a.pitch = a.prevPitch = a.roll = 0;
		a.health = p.health;
		p.desiredFOV = p.fOV = 90;
		p.minPitch = -90;
		p.maxPitch = 90;
		p.camera = a;
		p.playerstate = p.refire = p.damagecount = p.bonuscount = p.extralight = p.fixedcolormap = p.morphtics = 0;
		p.fixedcolormap = p.fixedlightlevel = -1;
		p.viewheight = a.viewHeight;
		p.crouchfactor = 1;
		p.crouchoffset = p.crouchviewdelta = 0;
		p.crouching = p.crouchdir = 0;
		p.mUSINFOactor = null;
		p.mUSINFOtics = -1;
		p.vel = Vec2.ZERO;
		a.ResetAirSupply(false);
		layers(p);
		if (fresh) a.OnRespawn();
		else {
			for (Actor i = a.inv; i != null; i = i.inv) i.Travelled();
			a.Travelled();
		}
		if (a.top() > a.ceilingZ) a.SetZ(a.ceilingZ - a.height);
		return a;
	}

	/** The same pawn goes on in the next level, with everything the scripts changed about it. */
	private static void arrive(Level level, Actor a, MapThing at) {
		level.adopt(a);
		a.target = a.lastEnemy = null;
		a.vel = Vec3.ZERO;
		a.pos = new Vec3(at.x, at.y, 0);
		a.link();
		Move.findFloorCeiling(a, 0);
		a.SetZ(a.floorZ);
		a.prev = a.pos;
		a.teleported = true;
		a.SetState(a.spawnState, false);
		for (Actor i = a.inv; i != null; i = i.inv) {
			level.adopt(i);
			i.link();
			Move.findFloorCeiling(i, Move.ONLY_SPAWN_POS);
		}
		PlayerInfo p = a.player;
		p.attacker = p.poisoner = null;
	}

	/** Changes the weapon like the number keys (slot 0 to 9), or to the next (10) and previous (11) one. */
	public static void pick(PlayerInfo p, int slot) {
		Actor w = slot == 10 ? p.mo.PickNextWeapon() : slot == 11 ? p.mo.PickPrevWeapon() : p.mo.PickWeapon(slot, true);
		if (w != null && p.playerstate == 0) p.mo.UseInventory(w);
	}

	/** Lifts the weapon again after a level change. */
	private static void layers(PlayerInfo p) {
		for (PSprite s = p.psprites, next; s != null; s = next) {
			next = s.next;
			s.Destroy();
		}
		p.psprites = null;
		p.pendingWeapon = p.readyWeapon;
		p.mo.BringUpWeapon();
	}

	public static void think(PlayerInfo p) {
		p.original_oldbuttons = p.original_cmd.buttons;
		p.original_cmd.set(p.cmd);
		// Marks of the last camera cut.
		p.cheats &= ~(1 << 14 | 1 << 15 | 1 << 26 | 1 << 28 | 1 << 29);
		p.mo.prevBob = p.bob;
		p.mo.PlayerThink();
	}

	static boolean timefrozen() {
		PlayerInfo p = Globals.players[0];
		return p != null && p.timefreezer != 0;
	}

	// ---- hurting and helping ----

	static void poison(PlayerInfo p, Actor poisoner, Actor source, int n) {
		if ((p.cheats & (GOD | GOD2)) != 0 || p.mo.bINVULNERABLE || p.mo.bNODAMAGE || n <= 0) return;
		p.poisoncount = Math.min(100, p.poisoncount + n);
		p.poisoner = source;
		p.poisontype = poisoner == null ? "none" : poisoner.damageType;
		p.poisonpaintype = poisoner == null ? "none" : poisoner.painType.equals("none") ? poisoner.damageType : poisoner.painType;
	}

	static void poisonDamage(PlayerInfo p, Actor source, int damage, boolean pain) {
		Actor a = p.mo;
		boolean telefrag = damage >= Combat.TELEFRAG && !a.bLAXTELEFRAGDMG;
		if (a.health <= 0 || (p.cheats & GOD2) != 0 || a.bNODAMAGE || !telefrag && (a.bINVULNERABLE || (p.cheats & GOD) != 0)) return;
		damage = Combat.factored(a, p.poisontype, Combat.modified(a, p.poisontype, (int) (damage * a.level.skill.damage), true, null, source, 0));
		if (damage <= 0) return;
		p.health = Math.max(0, p.health - damage);
		p.attacker = source;
		a.health -= damage;
		if (a.health <= 0) {
			int b = Combat.buddha(p);
			if (telefrag && b == 1) b = 0;
			if (b == 0) {
				a.special1 = damage;
				a.damageType = p.poisontype;
				a.Die(source, source, 0, "none");
				return;
			}
			p.health = a.health = 1;
		}
		if ((a.level.time & 63) == 0 && pain) {
			State s = a.FindState("pain." + p.poisonpaintype, false);
			if (s != null) a.SetState(s, false);
		}
	}

	static void secret(Actor a, boolean message, boolean sound) {
		if (a.player != null) a.player.secretcount++;
		if (a.OnGiveSecret(message, sound) && a.CheckLocalView(-1)) {
			if (message) Messages.add(Messages.Place.CENTER, Messages.localize("$SECRETMESSAGE"));
			if (sound) Sounds.play(null, "misc/secret", 0, Sounds.UI, 1, Sounds.NORMAL, 0, 0);
		}
		a.level.found_secrets++;
	}

	// ---- buttons ----

	static void weaponButtons(PlayerInfo p) {
		if (p.readyWeapon == null) return;
		int[][] checks = {{64, ZOOM}, {32, RELOAD}, {256, USER1}, {512, USER1 << 1}, {1024, USER1 << 2}, {2048, USER1 << 3}};
		String[] names = {"zoom", "reload", "user1", "user2", "user3", "user4"};
		for (int i = 0; i < names.length; i++) {
			if ((p.weaponState & checks[i][0]) == 0 || (p.cmd.buttons & checks[i][1]) == 0) continue;
			State s = p.readyWeapon.FindState(names[i], false);
			if (s == null) continue;
			PSprite.set(p, PSprite.WEAPON, s, false);
			return;
		}
	}

	static void falling(PlayerInfo p) {
		Actor a = p.mo;
		if (a.vel.z() <= -a.fallingScreamMinSpeed && a.vel.z() >= -a.fallingScreamMaxSpeed && a.alternative == null && a.waterLevel == 0 && !Sounds.playing(a, Sounds.VOICE, "*falling"))
			Sounds.play(a, "*falling", Sounds.VOICE, 0, 1, Sounds.NORMAL, 0, 0);
	}

	static void use(PlayerInfo p) {
		if ((p.cmd.buttons & USE) == 0) p.usedown = false;
		else if (!p.usedown) {
			p.usedown = true;
			useLines(p.mo);
		}
	}

	private static void useLines(Actor a) {
		Vec2 way = Vec2.polar(a.angle, a.useRange);
		if (!reach(a, way) && blocked(a, way)) fail(a);
	}

	private static void fail(Actor a) { Sounds.play(a, "*usefail", Sounds.VOICE, 0, 1, Sounds.IDLE, 0, 0); }

	private static boolean reach(Actor a, Vec2 way) {
		double x = a.pos.x(), y = a.pos.y();
		int any = Line.USE | Line.USE_THROUGH | Line.USE_BACK;
		for (Traverse.Cross c : Traverse.path(a.level, x, y, way.x(), way.y(), 0, true)) {
			if (c.thing() != null) {
				Actor t = c.thing();
				if (t == a || t.bDestroyed) continue;
				if (t.bUSESPECIAL && Specials.activateThing(t, a, false) || t.Used(a)) return true;
				continue;
			}
			Line l = c.line();
			int side = l.sideOf(x, y);
			if (l.special != 0 && (l.activation & any) != 0 && (side == 1 ? (l.activation & Line.USE_BACK) != 0 : (l.activation & any) != Line.USE_BACK)) {
				Specials.activate(l, a, side, side == 1 ? Line.USE_BACK : Line.USE);
				if (side == 1 || (l.activation & Line.USE) != 0) return true;
				continue;
			}
			if (!l.is(Line.BLOCK_EVERYTHING | Line.BLOCK_USE) && Opening.of(null, l, x + way.x() * c.frac(), y + way.y() * c.frac(), null).range > 0) continue;
			fail(a);
			return true;
		}
		return false;
	}

	/** Whether there is a plain wall in front, so that pressing "use" gives a grunt. */
	private static boolean blocked(Actor a, Vec2 way) {
		double x = a.pos.x(), y = a.pos.y();
		for (Traverse.Cross c : Traverse.lines(a.level, x, y, way.x(), way.y())) {
			Line l = c.line();
			if (l.special != 0) continue;
			if (l.portalTarget != null) return false;
			if (l.is(Line.BLOCKING | Line.BLOCK_EVERYTHING | Line.BLOCK_PLAYERS)) return true;
			Opening o = Opening.of(null, l, x + way.x() * c.frac(), y + way.y() * c.frac(), null);
			if (o.range <= 0 || o.bottom > a.pos.z() + a.maxStepHeight || o.top < a.top()) return true;
		}
		return false;
	}
}
