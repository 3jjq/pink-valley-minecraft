package pinkvalley.core;

import java.util.Locale;
import pinkvalley.script.Rng;
import pinkvalley.script.Rt;
import pinkvalley.script.Scripts;
import pinkvalley.script.State;
import pinkvalley.script.StateInfo;
import pinkvalley.script.ZClass;

/** Functions of the script class Actor that GZDoom has in C++. The scripts find them by name. */
public abstract class Actions extends ActorData {
	private Actor me() { return (Actor) this; }
	private static int random(String name) { return Rng.get(name).next(); }

	// ---- who is who ----

	/** An actor by its pointer number (EPointerFlags). */
	public Actor GetPointer(int p) {
		if (p == 0) return me();
		Actor from = me();
		if ((p & 0x4000) != 0) return Globals.players[0].mo;
		if ((p & (0x10 | 0x8000)) != 0 && (player != null || (p & 0x8000) != 0)) {
			FTranslatedLineTarget t = new FTranslatedLineTarget();
			Attack.bulletSlope(me(), t, 0);
			return t.linetarget;
		}
		if ((p & 1) != 0) return null;
		if ((p & 2) != 0) from = target;
		else if ((p & 4) != 0) from = master;
		else if ((p & 8) != 0) from = tracer;
		else if ((p & 0x40) != 0) return Globals.players[0].mo;
		else if ((p & 0x3f80) != 0) return null;
		return Actor.alive(from);
	}

	public int PlayerNumber() { return player == null ? 0 : player.number; }
	public boolean CheckLocalView(int consoleplayer) { return player != null && player.number == Globals.consoleplayer; }
	public void DisableLocalRendering(int number, boolean disable) { bINVISIBLE = disable; }
	public boolean IsFriend(Actor o) { return bFRIENDLY && o.bFRIENDLY; }
	boolean IsHostile(Actor o) { return bFRIENDLY != o.bFRIENDLY; }
	public boolean IsTeammate(Actor o) { return o != null && player != null && o.player != null && bFRIENDLY == o.bFRIENDLY; }
	public void SetFriendPlayer(PlayerInfo p) { friendPlayer = p == null ? 0 : p.number + 1; }
	public boolean HitFriend() { return Enemy.hitsFriend(me()); }
	public boolean PlayerSkinCheck() { return false; }
	public boolean ShouldPassThroughPlayer(Actor o) { return false; }

	public void CopyFriendliness(Actor o, boolean changeTarget, boolean resetHealth) {
		Actor a = me();
		if (health > 0 && a.CountsAsKill()) level.total_monsters--;
		tidToHate = o.tidToHate;
		lastLookActor = o.lastLookActor;
		lastLookPlayerNumber = o.lastLookPlayerNumber;
		bFRIENDLY = o.bFRIENDLY;
		bNOSIGHTCHECK = o.bNOSIGHTCHECK;
		bHUNTPLAYERS = o.bHUNTPLAYERS;
		bNOHATEPLAYERS = o.bNOHATEPLAYERS;
		bBOSSSPAWNED = o.bBOSSSPAWNED;
		friendPlayer = o.friendPlayer;
		if (changeTarget && o.target != null && !o.target.bNOTARGET && !o.target.bNEVERTARGET) lastHeard = target = o.target;
		if (resetHealth) health = a.SpawnHealth();
		if (health > 0 && a.CountsAsKill()) level.total_monsters++;
	}

	public void ClearCounters() {
		if (me().CountsAsKill() && health > 0) {
			level.total_monsters--;
			bCOUNTKILL = false;
		}
		if (bCOUNTITEM) {
			level.total_items--;
			bCOUNTITEM = false;
		}
		if (bCOUNTSECRET) {
			level.total_secrets--;
			bCOUNTSECRET = false;
		}
	}

	public boolean OkayToSwitchTarget(Actor o) {
		Actor a = me();
		if (o == null || o == a || o.bNEVERTARGET || !o.bSHOOTABLE || bNOTARGETSWITCH && target != null) return false;
		boolean hated = o.tid == tidToHate && tidToHate != 0;
		if ((master != null && o.zclass == master.zclass || o.master != null && zclass == o.master.zclass) && !IsHostile(o) && !hated && o.tidToHate == tidToHate) return false;
		Integer g = zclass.info("infightinggroup"), h = o.zclass.info("infightinggroup");
		if (g != null && g != 0 && g.equals(h) || bNOINFIGHTSPECIES && a.GetSpecies().equals(o.GetSpecies())) return false;
		if (o.bNOTARGET && !hated && !IsHostile(o) || threshold != 0 && !bQUICKTORETALIATE || IsFriend(o)) return false;
		boolean never = !bFORCEINFIGHTING && (bNOINFIGHTING || level.skill.noInfighting);
		if (never && o.player == null && !IsHostile(o) || tidToHate != 0 && tidToHate == o.tidToHate || o.player != null && bNOHATEPLAYERS) return false;
		return !(target != null && target.health > 0 && tidToHate != 0 && target.tid == tidToHate && random("switcher") < 128 && Sight.check(a, target, 0));
	}

	public static ZClass GetReplacement(ZClass c) { return c == null ? null : c.replacement(); }
	public static ZClass GetReplacee(ZClass c) {
		for (int i = 0; c != null && c.replaces != null && i < 10; i++) c = c.replaces;
		return c;
	}

	public DropItem GetDropItems() { return zclass.info("drops"); }

	public Actor FindInventory(ZClass type, boolean subclass) {
		if (type == null) return null;
		for (Actor i = Actor.alive(inv); i != null; i = Actor.alive(i.inv)) if (subclass ? i.zclass.isA(type) : i.zclass == type) return i;
		return null;
	}

	public Actor GiveInventoryType(ZClass type) {
		if (type == null) return null;
		Actor i = Actor.Spawn(type, pos, 0);
		if (i == null) return null;
		if (Rt.toInt(i.CallTryPickup(me())[0]) == 0) {
			i.Destroy();
			return null;
		}
		return i;
	}

	// ---- health, damage and death ----

	public int GetSpawnHealth() { return me().SpawnHealth(); }
	public boolean GiveBody(int num, int max) { return Combat.give(me(), num, max); }
	public int DamageMobj(Actor inflictor, Actor source, int damage, String mod, int flags, double angle) { return Combat.hurt(me(), inflictor, source, damage, mod, flags, angle); }
	public void Die(Actor source, Actor inflictor, int flags, String means) { Combat.die(me(), source, inflictor, flags, means); }
	public static int ApplyDamageFactors(ZClass c, String type, int damage, int otherwise) { return Combat.factored(c, type, damage, otherwise); }

	public int DoSpecialDamage(Actor t, int damage, String type) {
		if (t.player == null) return damage;
		if (t.player.mo == t && damage < 1000 && (t.player.cheats & (1 << 1 | 1 << 25)) != 0) return -1;
		if (poisonDamage > 0 && poisonDuration == Integer.MIN_VALUE) {
			Players.poison(t.player, me(), target, poisonDamage);
			damage >>= 1;
		}
		return damage;
	}

	public int TakeSpecialDamage(Actor inflictor, Actor source, int damage, String type) {
		Actor a = me();
		if (type.equals("massacre") || a.FindState("death", false) != null || !zclass.hasLabel("death.")) return damage;
		if (inflictor != null && !inflictor.deathType.equals("none")) type = inflictor.deathType;
		State s = a.FindState("death." + type, type.equals("ice"));
		if (s == null && type.equals("ice") && !bNOICEDEATH && (player != null || bISMONSTER)) s = a.FindState("genericfreezedeath", false);
		return s == null ? -1 : damage;
	}

	/** What the filter and species arguments of the damage and kill actions let through. */
	private static boolean passes(Actor a, ZClass filter, String species, boolean exFilter, boolean exSpecies, boolean either) {
		boolean f = filter == null || a.zclass == filter != exFilter, s = species == null || species.isEmpty() || species.equals("none") || a.GetSpecies().equals(species) != exSpecies;
		return either ? f || s : f && s;
	}

	private void harm(Actor t, int amount, String type, int flags, ZClass filter, String species, int src, int inflict) {
		Actor source = GetPointer(src), by = GetPointer(inflict);
		if (t == null || !passes(t, filter, species, (flags & 64) != 0, (flags & 128) != 0, (flags & 256) != 0)) return;
		int f = 0;
		if ((flags & 1) != 0) f |= Combat.FOILINVUL;
		if ((flags & 16) != 0) f |= Combat.FOILBUDDHA;
		if ((flags & (4 | 8)) != 0) f |= Combat.NO_FACTOR;
		if ((flags & 2) == 0 || (flags & 4) != 0) f |= Combat.NO_ARMOR;
		if ((flags & 4) != 0) amount += t.health;
		if ((flags & 32) != 0) f |= Combat.NO_PROTECT;
		if ((flags & 512) != 0 && by != null) type = by.damageType;
		if (amount > 0) Combat.damage(t, by, source, amount, type, f, 0);
		else if (amount < 0) Combat.give(t, -amount, 0);
	}

	private void kill(Actor t, String type, int flags, ZClass filter, String species, int src, int inflict) {
		Actor source = GetPointer(src), by = GetPointer(inflict);
		if (!passes(t, filter, species, (flags & 16) != 0, (flags & 32) != 0, (flags & 64) != 0)) return;
		int f = Combat.NO_ARMOR | Combat.NO_FACTOR;
		if ((flags & 1) != 0) f |= Combat.FOILINVUL;
		if ((flags & 8) != 0) f |= Combat.FOILBUDDHA;
		if (t.bMISSILE && (flags & 2) != 0 && (!t.bINVULNERABLE || (flags & 1) != 0) && (!t.bBUDDHA || (flags & 8) != 0) && !t.bNODAMAGE) Combat.explode(t, null, null, false, "none");
		if ((flags & 4) == 0) Combat.damage(t, by, source, t.health, type, f, 0);
	}

	public void A_DamageSelf(int amount, String type, int flags, ZClass filter, String species, int src, int inflict) { harm(me(), amount, type, flags, filter, species, src, inflict); }
	public void A_DamageTarget(int amount, String type, int flags, ZClass filter, String species, int src, int inflict) { harm(target, amount, type, flags, filter, species, src, inflict); }
	public void A_KillTarget(String type, int flags, ZClass filter, String species, int src, int inflict) { if (target != null) kill(target, type, flags, filter, species, src, inflict); }
	public void A_KillChildren(String type, int flags, ZClass filter, String species, int src, int inflict) {
		for (Actor a : level.actors()) if (!a.bDestroyed && a.master == this) kill(a, type, flags, filter, species, src, inflict);
	}

	public void A_SetHealth(int h, int ptr) {
		Actor a = GetPointer(ptr);
		if (a == null) return;
		a.health = Math.max(1, h);
		if (a.player != null) a.player.health = a.player.mo.health = a.health;
	}

	public void A_ResetHealth(int ptr) {
		Actor a = GetPointer(ptr);
		if (a == null || a.health <= 0) return;
		if (a.player != null) a.player.health = a.player.mo.health = ((Actor) a.player.mo.zclass.defaults()).health;
		else a.health = a.SpawnHealth();
	}

	public void A_NoBlocking(boolean drop) { Combat.unblock(me(), drop); }
	/** No level of the PK3 has a boss action, and none of its monsters has the Doom boss flags. */
	public void A_BossDeath() {}
	/** Dead bodies are only ground by crushing sectors. */
	public boolean Grind(boolean items) { return Combat.grind(me(), items); }
	public void ExplodeMissile(Line l, Actor t, boolean sky) { Combat.explode(me(), l, t, sky, "none"); }
	public Actor SpawnBlood(Vec3 p, double dir, int damage) { return Combat.spawnBlood(me(), p, dir, damage); }
	public void BloodSplatter(Vec3 p, double dir, boolean axe) { Combat.splatter(me(), p, axe); }
	public void SoundAlert(Actor t, boolean splash, double max) { Combat.noise(me(), t, splash, max); }
	public void Activate(Actor by) { Combat.activate(me()); }
	public void Deactivate(Actor by) { Combat.deactivate(me(), by); }
	public void GiveSecret(boolean message, boolean sound) { Players.secret(me(), message, sound); }

	// ---- attacks ----

	public boolean CheckMeleeRange(double range) { return Enemy.inMelee(me(), range); }
	public int RadiusAttack(Actor by, int damage, double distance, String mod, int flags, double full, String species) { return Attack.blast(me(), by, damage, distance, mod, flags, full, species); }
	public double AimLineAttack(double angle, double distance, FTranslatedLineTarget t, double vrange, int flags, Actor only, Actor friender) { return Attack.aim(me(), angle, distance, t, vrange, flags, only, friender); }
	public double BulletSlope(FTranslatedLineTarget t, int flags) { return Attack.bulletSlope(me(), t, flags); }
	public Object[] LineAttack(double angle, double distance, double pitch, int damage, String type, ZClass puff, int flags, FTranslatedLineTarget t, double z, double forward, double side) {
		return Attack.shoot(me(), angle, distance, pitch, damage, type, puff, flags, t, z, forward, side);
	}
	public boolean CheckMissileSpawn(double max) { return Attack.launch(me(), max); }
	public Actor SpawnMissileXYZ(Vec3 p, Actor dest, ZClass type, boolean check, Actor owner) { return Attack.toward(p, me(), dest, type, check, owner); }
	public Actor SpawnMissileAngleZSpeed(double z, ZClass type, double angle, double vz, double speed, Actor owner, boolean check) { return Attack.straight(me(), z, type, angle, vz, speed, owner, check); }
	public Object[] SpawnPlayerMissile(ZClass type, double a, double x, double y, double z, FTranslatedLineTarget t, boolean nofreeaim, boolean noautoaim, int flags) {
		return Attack.byPlayer(me(), type, a == 1e37 ? angle : a, x, y, z, t, nofreeaim, noautoaim, flags);
	}
	public Actor A_SpawnProjectile(ZClass type, double height, double side, double angle, int flags, double pitch, int ptr) { return Attack.project(me(), type, height, side, angle, flags, pitch, GetPointer(ptr)); }

	public void A_CustomMeleeAttack(int damage, String hit, String miss, String type, boolean bleed) {
		Actor a = me();
		if (type.equals("none")) type = "melee";
		if (target == null) return;
		Enemy.face(a, target, 0, 270, 0, 0, 0, 0);
		boolean near = Enemy.inMelee(a, -1);
		Sounds.play(a, near ? hit : miss, Sounds.WEAPON, 0, 1, Sounds.NORMAL, 0, 0);
		if (!near) return;
		Actor t = target;
		int dealt = Combat.damage(t, a, a, damage, type, 0, 0);
		if (bleed) Combat.traceBleed(dealt > 0 ? dealt : damage, t, a);
	}

	public void A_CustomRailgun(int damage, int side, int color1, int color2, int flags, int aim, double maxdiff, ZClass puff, double spreadXy, double spreadZ, double range, int duration, double sparsity,
		double drift, ZClass spawn, double up, int spiral, int limit, double lead) {
		Actor a = me();
		Vec3 at = pos;
		double yaw = angle, tilt = pitch;
		if (aim != 0 && target == null) return;
		if (bSTEALTH) visdir = 1;
		bAMBUSH = false;
		if (aim != 0) angle = a.AngleTo(target, false);
		FTranslatedLineTarget t = new FTranslatedLineTarget();
		pitch = Attack.aim(a, angle, 32 * 64, t, 60, 0, aim != 0 ? target : null, null);
		if (aim != 0) {
			if (t.linetarget == null) pitch = -Math.toDegrees(Math.atan2(target.center() - a.center() - floorClip, a.Distance2D(target)));
			yaw = angle = ahead(lead);
			if (aim == 1) {
				a.SetXYZ(pos.plus(side * Rt.cos(angle), side * Rt.sin(angle), 0));
				side = 0;
				angle = ahead(lead);
			}
			if (Attack.shadowed(a, target)) angle += Rng.get("crailgun").random2() * (45 / 256.0);
		}
		if ((flags & 4) == 0) {
			spreadXy *= Rng.get("crailgun").random2() / 255.0;
			spreadZ *= Rng.get("crailgun").random2() / 255.0;
		}
		// The one railgun of the PK3 is silent and has an invisible trail, so its colours are not kept.
		Attack.rail(a, damage, side, up, flags, puff, spreadXy, spreadZ, range == 0 ? 8192 : range, 0);
		a.SetXYZ(at);
		angle = yaw;
		pitch = tilt;
	}

	private double ahead(double lead) { return target.pos.xy().minus(target.vel.xy().times(lead)).minus(pos.xy()).angle(); }

	public void A_SeekerMissile(int threshold, int max, int flags, int chance, int distance) {
		if ((flags & 1) != 0 && tracer == null && random("seekermissile") < chance) tracer = Enemy.roughSearch(me(), distance, true, 0);
		if (!Attack.seek(me(), Math.clamp(threshold, 0, 90), Math.clamp(max, 0, 90), (flags & 2) != 0, (flags & 4) != 0) && (flags & 1) != 0) tracer = null;
	}

	// ---- monsters ----

	public void A_Look() { Enemy.look(me()); }
	public void A_Look2() { Enemy.look2(me()); }
	public void A_LookEx(int flags, double minSee, double maxSee, double maxHear, double fov, Object label) { Enemy.lookEx(me(), flags, minSee, maxSee, maxHear, fov, me().FindState(label, false)); }
	public void A_Wander(int flags) { Enemy.wander(me(), flags); }
	public void A_Chase(Object melee, Object missile, int flags) {
		boolean usual = "_a_chase_default".equals(melee) && "_a_chase_default".equals(missile);
		if (!usual && (flags & 8) != 0 && Enemy.resurrect(me(), false)) return;
		Enemy.chase(me(), "_a_chase_default".equals(melee) ? meleeState : me().FindState(melee, false), "_a_chase_default".equals(missile) ? missileState : me().FindState(missile, false), usual ? 0 : flags);
	}
	public void A_VileChase() { if (!Enemy.resurrect(me(), true)) Enemy.chase(me(), meleeState, missileState, 0); }
	public boolean IsVisible(Actor o, boolean allaround, LookExParams p) { return Enemy.visible(me(), o, allaround, p); }
	public void A_Face(Actor o, double maxTurn, double maxPitch, double a, double p, int flags, double z) { Enemy.face(me(), o, maxTurn, maxPitch, a, p, flags, z); }

	// ---- questions ----

	public boolean CheckSight(Actor t, int flags) { return t != null && Sight.check(me(), t, flags); }

	private static Actor[] watchers() {
		PlayerInfo p = Globals.players[0];
		return p.camera != null && p.camera.player == null ? new Actor[] {p.mo, p.camera} : new Actor[] {p.mo};
	}

	public boolean CheckIfSeen() {
		for (Actor w : watchers()) if (Sight.check(w, me(), Sight.IGNORE_VISIBILITY)) return false;
		return true;
	}

	public boolean CheckRange(double range, boolean flat) {
		for (Actor w : watchers()) {
			double eye = w.center(), dz = flat ? 0 : eye > me().top() ? me().top() - eye : eye < pos.z() ? pos.z() - eye : 0, d = w.Distance2D(me());
			if (d * d + dz * dz <= range * range) return false;
		}
		return true;
	}

	public boolean CheckProximity(ZClass type, double distance, int count, int flags, int ptr) {
		Actor ref = GetPointer(ptr);
		if (ref == null || type == null || distance <= 0) return false;
		boolean sets = (flags & (64 | 128 | 256)) != 0, prefers = (flags & (512 | 1024)) != 0, result = false;
		int n = 0;
		double closer = distance, farther = 0;
		Actor pick = null;
		for (Actor a : level.actors()) {
			if (a == ref || a.bUNMORPHED || ((flags & 1) != 0 ? !a.zclass.isA(type) : a.zclass != type) || a.owner != null) continue;
			double d = ref.Distance2D(a), z = ref.pos.z() > a.pos.z() ? ref.pos.z() - a.top() : a.pos.z() - ref.top();
			if (d >= distance || (flags & 4) == 0 && z >= distance) continue;
			if ((flags & 4096) != 0 && !Sight.check(a, ref, Sight.IGNORE_VISIBILITY | Sight.IGNORE_WATER)) continue;
			if (a.bKILLED ? (flags & (8 | 16)) == 0 : (flags & 16) != 0) continue;
			if (sets) {
				if ((flags & 1024) != 0 && d < closer) {
					pick = a;
					closer = d;
				} else if ((flags & 512) != 0 && d > farther) {
					pick = a;
					farther = d;
				} else if (pick == null) pick = a;
			}
			if (++n > count) {
				result = (flags & (2 | 32)) == 0;
				if (!sets || !prefers) break;
			}
		}
		if (pick != null) {
			Actor to = (flags & 2048) != 0 ? ref : me();
			if ((flags & 64) != 0) to.target = pick;
			if ((flags & 128) != 0) to.master = pick;
			if ((flags & 256) != 0) to.tracer = pick;
		}
		return n == count || (n < count ? (flags & 2) != 0 && (flags & 32) == 0 : result);
	}

	public boolean CheckIfTargetInLOS(double fov, int flags, double max, double close) {
		Actor a = me(), t;
		boolean sight = (flags & 2) == 0;
		if (player == null) {
			if ((flags & 64) != 0) t = master;
			else if (bMISSILE && (flags & 1) != 0 || (flags & 4096) != 0) t = bSEEKERMISSILE || (flags & 4096) != 0 ? tracer : null;
			else t = target;
			if (t == null || (flags & 32) != 0 && t.health <= 0) return false;
		} else {
			FTranslatedLineTarget f = new FTranslatedLineTarget();
			Attack.aim(a, angle, 32 * 64, f, (flags & 2048) != 0 ? 0.5 : 0, Attack.PORTAL_RESTRICT, null, null);
			t = f.linetarget;
			if (t == null) return false;
			boolean los = (flags & 128) != 0, flip = (flags & 256) != 0;
			if (los == flip) fov = 0;
			if (!los) sight = false;
		}
		if ((flags & 1024) != 0 && t.player == null && !t.bISMONSTER || (flags & 512) != 0 && IsFriend(t)) return false;
		double d = a.Distance3D(t);
		if (max != 0 && d > max) return false;
		if (close != 0 && d < close) {
			if ((flags & 16) != 0) return false;
			if ((flags & 4) != 0) fov = 0;
			if ((flags & 8) != 0) sight = false;
		}
		Actor eye = (flags & 128) != 0 ? t : a, seen = eye == a ? t : a;
		if (sight && !Sight.check(eye, seen, Sight.IGNORE_VISIBILITY)) return false;
		if ((flags & 256) != 0) {
			Actor s = eye;
			eye = seen;
			seen = s;
		}
		fov = Math.min(fov, 360);
		return fov <= 0 || Math.abs(Actor.turn(eye.AngleTo(seen, false) - eye.angle)) <= fov / 2;
	}

	public boolean CheckFlag(String name, int ptr) {
		Actor a = GetPointer(ptr);
		return a != null && Scripts.current.flag(a, name.toLowerCase(Locale.ROOT));
	}

	public void A_ChangeFlag(String name, boolean on) {
		Actor a = me();
		String n = name.toLowerCase(Locale.ROOT);
		boolean kill = health > 0 && a.CountsAsKill(), item = bCOUNTITEM, secret = bCOUNTSECRET, links = n.endsWith("noblockmap") || n.endsWith("nosector");
		if (links) a.unlink();
		Scripts.current.flag(a, n, on);
		if (links) a.link();
		level.total_monsters += (health > 0 && a.CountsAsKill() ? 1 : 0) - (kill ? 1 : 0);
		level.total_items += (bCOUNTITEM ? 1 : 0) - (item ? 1 : 0);
		level.total_secrets += (bCOUNTSECRET ? 1 : 0) - (secret ? 1 : 0);
	}

	public static State A_Jump(Actor self, Object invoker, StateInfo info, int chance, Object label, Object[] more) {
		int n = more == null ? 0 : more.length;
		Object to = n == 0 ? label : pick(label, more, Rng.get("cajump").below(n + 1));
		return chance >= 256 || random("cajump") < chance ? Rt.resolveState(self, invoker, info, to) : null;
	}

	private static Object pick(Object first, Object[] more, int i) { return i == 0 ? first : more[i - 1]; }

	/** Whether a state belongs to an unbroken row of frames. */
	public static boolean InStateSequence(State s, State base) {
		for (State t = base; t != null; t = t.nextState) {
			if (t == s) return true;
			if (t.nextState != t.plus(1)) return false;
		}
		return false;
	}

	public double GetCVar(String name) {
		Object v = CVars.get(name.toLowerCase(Locale.ROOT));
		return v instanceof Boolean b ? b ? 1 : 0 : v instanceof Number n ? n.doubleValue() : 0;
	}

	// ---- sounds ----

	public void A_StartSound(String s, int slot, int flags, double volume, double attenuation, double pitch, double start) { Sounds.play(me(), s, slot, flags, volume, attenuation, pitch, start); }
	public void A_StartSoundIfNotSame(String s, String other, int slot, int flags, double volume, double attenuation, double pitch, double start) {
		if (!s.equalsIgnoreCase(other)) A_StartSound(s, slot, flags, volume, attenuation, pitch, start);
	}
	public void A_PlaySound(String s, int slot, double volume, boolean loop, double attenuation, boolean local, double pitch) {
		if (loop) slot |= Sounds.LOOP | Sounds.NO_STOP;
		if (local) slot |= Sounds.LOCAL;
		A_StartSound(s, slot & 7, slot & ~7, volume, attenuation, pitch, 0);
	}
	public void A_PlaySoundEx(String s, String slot, boolean loop, int fade) {
		int c = Math.max(0, java.util.List.of("auto", "weapon", "voice", "item", "body", "soundslot5", "soundslot6", "soundslot7").indexOf(slot.toLowerCase(Locale.ROOT)));
		if (!loop || !Sounds.playing(me(), c, s)) Sounds.play(me(), s, c, loop ? Sounds.LOOP : 0, 1, fade == -1 ? Sounds.STATIC : fade == 1 || fade == 2 ? Sounds.NONE : Sounds.NORMAL, 0, 0);
	}
	public void A_StopSound(int slot) { Sounds.out.stop(this, slot); }
	public void A_StopSounds(int from, int to) { for (int i = from == 0 && to == 0 ? 0 : from; i <= (from == 0 && to == 0 ? 7 : Math.min(to, 255)); i++) Sounds.out.stop(this, i); }
	public void A_SoundVolume(int slot, double volume) { Sounds.out.volume(this, slot, volume); }
	public void A_SoundPitch(int slot, double pitch) { Sounds.out.pitch(this, slot, pitch); }

	public void A_Pain() {
		String s = painSound;
		if (player != null && alternative == null) {
			String amount = "*pain" + (health < 25 ? 25 : health < 50 ? 50 : health < 75 ? 75 : 100), type = player.lastDamageType;
			s = amount;
			if (!type.equals("none")) s = Sounds.out.exists(amount + "-" + type) ? amount + "-" + type : Sounds.out.exists("*pain-" + type) ? "*pain-" + type : amount;
		}
		Sounds.play(me(), s, Sounds.VOICE, 0, 1, Sounds.NORMAL, 0, 0);
	}

	private String cry(String name) {
		String typed = name + "-" + player.lastDamageType;
		return Sounds.out.exists(typed) ? typed : Sounds.out.exists(name) ? name : "";
	}

	public void A_PlayerScream() {
		String s = deathSound;
		int channel = Sounds.VOICE;
		if (s.isEmpty() && player == null) s = "*death";
		if (s.isEmpty() && special1 < 10) s = cry("*wimpydeath");
		if (s.isEmpty() && health <= -50) {
			if (health > -100) s = cry("*crazydeath");
			if (s.isEmpty()) s = cry("*xdeath");
			if (s.isEmpty() && !(s = cry("*gibbed")).isEmpty()) channel = Sounds.BODY;
		}
		if (s.isEmpty()) s = cry("*death");
		if (channel != Sounds.VOICE) for (int i = 0; i < 8; i++) if (i != Sounds.WEAPON && i != Sounds.VOICE) Sounds.out.stop(this, i);
		Sounds.play(me(), s, channel, 0, 1, Sounds.NORMAL, 0, 0);
	}

	// ---- the player's pawn ----

	/** No PainFlash is set in the PK3. */
	public int GetPainFlashForType(String type) { return 0; }
	public void MarkPlayerSounds() {}
	/** The player has no crouching sprite, so the engine squeezes the usual one. */
	public int SetupCrouchSprite(int c) { return 1; }
	public void CheckWeaponButtons() { Players.weaponButtons(player); }
	public void CheckEnvironment() { Players.falling(player); }
	public void CheckUse() { Players.use(player); }
	public void CheatSuicide() { Combat.damage(me(), me(), me(), Combat.TELEFRAG, "suicide", 0, 0); }
	/** Lights are found by the renderer through the actor itself. */
	public void AttachLight() {}
	public void ActivateLight() {}
	public void DeactivateLight() {}
	/** The maps have no music changing things. */
	public void CheckMusicChange() {}

	public static void PrintPickupMessage(boolean local, String s) { if (local) Messages.add(Messages.Place.PICKUP, Messages.localize(s)); }

	/** Runs the states of a CustomInventory in one go. True when one of its actions worked. */
	public boolean CallStateChain(Actor actor, State s) {
		boolean result = false;
		State saved = curState;
		for (int counter = 0; s != null; ) {
			curState = s;
			boolean worked = true;
			State next = null;
			if (s.hasAction()) {
				Object r = s.run(actor, me(), new StateInfo(s, StateInfo.CHAIN, PSprite.WEAPON));
				if (r instanceof Object[] m) {
					next = m[0] instanceof State t ? t : null;
					worked = Rt.toInt(m[1]) != 0;
				} else if (r instanceof State || r == State.NO_JUMP) {
					next = r instanceof State t ? t : null;
					worked = false;
				} else if (r instanceof Boolean b) worked = b;
				result |= worked;
			}
			if (next == null) {
				next = s.nextState;
				// A state that loops to itself ends the chain.
				if (s == next) break;
			}
			if (++counter >= 10000) break;
			s = next;
		}
		curState = saved;
		return result;
	}

	// ---- place and look ----

	public boolean IsFrozen() {
		if (!level.frozen && !Players.timefrozen()) return false;
		return !bNOTIMEFREEZE && (player == null || player.timefreezer == 0);
	}

	public void FallAndSink(double pull, double oldFloor) { Physics.fall(me(), pull, oldFloor); }
	/** Nothing in the PK3 splashes, it brings no TERRAIN definitions. */
	public boolean HitFloor() { return false; }
	public boolean HitWater(Sector s, Vec3 p, boolean above, boolean alert, boolean force, int flags) { return false; }
	public Object GetFloorTerrain() { return null; }
	/** Height sectors (Transfer_Heights) are not used by any map. */
	public void CheckFakeFloorTriggers(double oldZ, boolean eyes) {}
	public void ClearFOVInterpolation() {}
	public double DistanceBySpeed(Actor o, double speed) { return Math.max(1, me().Distance2D(o) / speed); }
	public double GetBobOffset(double frac) { return bFLOATBOB ? Rt.sin((floatBobPhase + level.maptime + frac) * (360 / 64.0) * (floatBobFactor == 0 ? 1 : floatBobFactor)) * 8 * floatBobStrength : 0; }

	/** Friction, and how much of the push that leaves for walking. */
	public Object[] GetFriction() {
		double f = Move.friction(me()), m = 1 / 32.0;
		if (f >= Move.FRICTION) m = ((0x10092 - f * 65536) * 1024 / 4352 + 568) / 65536;
		else m = (f * 65536 - 0xdb34) * 10 / 0x80 / 65536;
		m = Math.max(m, 1 / 2048.0);
		// On mud it gets easier with speed.
		double v = vel.xy().length(), slow = 15000 / 65536.0;
		if (f < Move.FRICTION) m *= v > slow * 4 ? 8 : v > slow * 2 ? 4 : v > slow ? 2 : 1;
		return new Object[] {f, m};
	}

	public void ChangeTid(int n) { tid = n; }

	public boolean TeleportMove(Vec3 p, boolean telefrag, boolean modify) { return Teleport.move(me(), p, telefrag, modify); }

	public boolean A_SetSize(double r, double h, boolean test) {
		Actor a = me();
		double oldR = radius, oldH = height;
		a.unlink();
		radius = r < 0 ? radius : r;
		height = h < 0 ? height : h;
		a.link();
		if (test && !Move.fits(a)) {
			a.unlink();
			radius = oldR;
			height = oldH;
			a.link();
			return false;
		}
		if (player != null && player.mo == a) a.fullHeight = height;
		return true;
	}

	public void A_SetAngle(double to, int flags, int ptr) {
		Actor a = GetPointer(ptr);
		if (a == null) return;
		a.angle = to;
		if ((flags & 2) == 0) a.prevAngle = to;
	}

	public void A_SetPitch(double to, int flags, int ptr) {
		Actor a = GetPointer(ptr);
		if (a == null) return;
		if (a.player != null || (flags & 1) != 0) to = Math.clamp(to, a.player != null ? a.player.minPitch : -90, a.player != null ? a.player.maxPitch : 90);
		a.pitch = to;
		if ((flags & 2) == 0) a.prevPitch = to;
	}

	public void A_Recoil(double speed) { me().Thrust(speed, angle + 180); }
	public void A_SetRenderStyle(double a, int style) {
		alpha = Math.clamp(a, 0, 1);
		renderStyle = style;
	}
	public void A_SetTranslation(String name) { translation = Translations.id(name); }
	public void A_SetBlend(int c1, double a1, int tics, int c2, double a2) { if (player != null) level.add(new Blend(me(), c1, a1, c2, a2, tics)); }
	public void A_Log(String s, boolean local) { if (!local || CheckLocalView(-1)) Messages.log(Messages.localize(s)); }

	/** Fades a colour over the player's view. */
	static final class Blend extends Thinker {
		final Actor who;
		final int total;
		final double[] from, to;
		int left;

		Blend(Actor who, int c1, double a1, int c2, double a2, int tics) {
			this.who = who;
			total = left = tics;
			from = parts(c1, a1);
			to = parts(c2, a2);
		}

		private static double[] parts(int c, double a) {
			// Solid white stands for "no colour".
			if (c == -1) c = 0;
			return new double[] {(c >> 16 & 255) / 255.0, (c >> 8 & 255) / 255.0, (c & 255) / 255.0, a};
		}

		private void set(double t) {
			PlayerInfo p = who.player;
			if (p == null) return;
			p.blendR = from[0] * (1 - t) + to[0] * t;
			p.blendG = from[1] * (1 - t) + to[1] * t;
			p.blendB = from[2] * (1 - t) + to[2] * t;
			p.blendA = from[3] * (1 - t) + to[3] * t;
		}

		@Override public void Tick() {
			if (who.bDestroyed || who.player == null || --left <= 0) Destroy();
			else set(1 - (double) left / total);
		}

		@Override public void OnDestroy() {
			to[3] = 0;
			set(1);
		}
	}
}
