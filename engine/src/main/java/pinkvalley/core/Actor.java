package pinkvalley.core;

import java.util.ArrayList;
import java.util.List;
import pinkvalley.script.Ref;
import pinkvalley.script.Rng;
import pinkvalley.script.Rt;
import pinkvalley.script.Sprites;
import pinkvalley.script.State;
import pinkvalley.script.StateInfo;
import pinkvalley.script.ZClass;

/** Native part of the script class Actor. */
public class Actor extends Actions {
	/** "Not given" for optional numbers. */
	private static final double DEFAULT = 1e37;

	/** Squares of the block map this actor is linked into. */
	int[] blocks;
	int validcount;
	/** Sectors the actor's box touches. */
	List<Sector> touching = List.of();

	// Declared by script classes further down, but needed here too.
	public Actor owner;
	public int amount;
	public double yAdjust, viewHeight, fastSpeed, waterClimbSpeed, attackZOffset, useRange, fullHeight, fallingScreamMinSpeed, fallingScreamMaxSpeed, prevBob, weaponScaleX, weaponScaleY;
	public double jumpZ;
	public int maxHealth, bonusHealth, weaponFlags;
	public String ripSound = "", pushSound = "", mode = "none", armorType = "none";
	/** Set during a Heretic style bounce, whose death state must not end the flight. */
	public boolean bINBOUNCE;
	/** Direction one tic ago, for the picture between two tics. */
	public double prevAngle, prevPitch;
	/** Moved at once this tic, so the camera must not glide. */
	public boolean teleported;

	// ---- written in the scripts, called from Java ----

	public boolean ShouldSpawn() { return true; }
	public boolean CheckUnmorph() { return false; }
	public void DoEffect() {}
	public void PlayDiveOrSurfaceSounds(int oldlevel) {}
	public boolean CanCollideWith(Actor other, boolean passive) { return true; }
	public void CollidedWith(Actor other, boolean passive) {}
	/** -1 = normal hit, 0 = stop, 1 = fly on. */
	public int SpecialMissileHit(Actor victim) { return -1; }
	public void PlayIdle() {}
	public int SpecialBounceHit(Actor o, Line l, Plane p, boolean is3DFloor) { return -1; }
	public void ApplyKickback(Actor inflictor, Actor source, int damage, double angle, String mod, int flags) {}
	public void ModifyDamage(int damage, String type, Ref out, boolean passive, Actor inflictor, Actor source, int flags) {}
	public void AbsorbDamage(int damage, String type, Ref out, Actor inflictor, Actor source, int flags) {}
	public void OwnerDied() {}
	public void Touch(Actor toucher) {}
	public int GetGibHealth() { return -1000; }
	public double GetDeathHeight() { return height; }
	public ZClass GetBloodType(int type) { return null; }
	public Actor A_DropItem(ZClass item, int amount, int chance) { return null; }
	public int GetMaxHealth(boolean withupgrades) { return SpawnHealth(); }
	public void SpawnLineAttackBlood(Actor attacker, Vec3 at, double angle, int original, int actual) {}
	public boolean CanResurrect(Actor o, boolean passive) { return true; }
	public boolean Used(Actor user) { return false; }
	public void PlayerSquatView(Actor on) {}
	public void PlayerLandedMakeGruntSound(Actor on) {}
	public boolean OnGiveSecret(boolean printmsg, boolean playsound) { return true; }
	public Object[] CallTryPickup(Actor toucher) { return null; }
	public Object[] CheckAddToSlots() { return null; }
	/** Colour that an item puts over the view. */
	public int GetBlend() { return 0; }
	// Of the player's pawn.
	public void PlayerThink() {}
	public Vec2 BobWeapon(double ticfrac) { return Vec2.ZERO; }
	public void GiveDefaultInventory() {}
	public void ObtainInventory(Actor from) {}
	public void OnRespawn() {}
	public void PlayerFinishLevel(int mode, int flags) {}
	public void Travelled() {}
	public Actor PickWeapon(int slot, boolean checkammo) { return null; }
	public Actor PickNextWeapon() { return null; }
	public Actor PickPrevWeapon() { return null; }
	public boolean UseInventory(Actor item) { return false; }
	public boolean ResetAirSupply(boolean gasp) { return false; }
	public void BringUpWeapon() {}
	public void DropWeapon() {}
	public boolean GiveInventory(ZClass type, int amount, boolean givecheat) { return false; }
	public boolean TakeInventory(ZClass type, int amount, boolean fromdecorate, boolean notakeinfinite) { return false; }
	public void ClearInventory() {}
	public boolean CheckAmmo(int fireMode, boolean autoSwitch, boolean requireAmmo, int ammocount) { return false; }

	// ---- spawning ----

	/** Creates an actor. "z" may be one of the special heights of Level. */
	static Actor create(Level level, ZClass type, double x, double y, double z, boolean mapThing) {
		if (type.isAbstract()) {
			level.problems.add("abstract class " + type.displayName + " cannot be spawned");
			return null;
		}
		Actor a = (Actor) type.defaults().copy();
		a.touching = List.of();
		level.add(a);
		a.spawnTime = level.totaltime;
		a.pos = a.prev = new Vec3(x, y, z);
		a.health = a.SpawnHealth();
		if (a.gravity == 0) a.bNOGRAVITY = true;
		Rng rng = Rng.get("spawnmobj");
		if (a.bISMONSTER) {
			if (a.bALWAYSFAST) a.reactionTime = 0;
			a.lastLookPlayerNumber = rng.next() % 8;
			a.tidToHate = 0;
		}
		// The action of the first frame is not run here.
		State st = a.spawnState;
		a.curState = st;
		a.tics = st.duration();
		a.sprite = st.sprite;
		a.frame = Math.max(0, st.frame);
		a.bBRIGHT = st.bright;
		if (mapThing && !(a.bFIXMAPTHINGPOS && a.offLines())) a.link(level.map.sectorOfThing(x, y));
		else a.link();
		Sector s = a.curSector;
		a.dropoffZ = a.floorZ = s.floorplane.z(x, y);
		a.ceilingZ = s.ceilingplane.z(x, y);
		if (z == Level.ON_FLOOR || z == Level.FLOAT_RANDOM) a.SetZ(a.floorZ);
		else if (z == Level.ON_CEILING) a.SetZ(a.ceilingZ - a.height);
		if (mapThing || a.bNOINTERACTION && type.isA("playerpawn")) {
			a.floorsector = a.ceilingsector = s;
			a.floorpic = s.surface[Sector.FLOOR].texture;
			a.ceilingpic = s.surface[Sector.CEILING].texture;
		} else Move.findFloorCeiling(a, type.isA("playerpawn") ? 0 : Move.ONLY_SPAWN_POS);
		a.spawnPoint = new Vec3(x, y, 0);
		if (z == Level.ON_FLOOR) a.SetZ(a.floorZ);
		else if (z == Level.ON_CEILING) a.SetZ(a.ceilingZ - a.height);
		else if (z == Level.FLOAT_RANDOM) {
			double space = a.ceilingZ - a.height - a.floorZ;
			a.SetZ(space > 48 ? (space - 40) * rng.next() / 256.0 + a.floorZ + 40 : a.floorZ);
		} else a.spawnPoint = a.spawnPoint.withZ(a.pos.z() - s.floorplane.z(x, y));
		if (a.floatBobPhase == -1) a.floatBobPhase = rng.next();
		a.floorClip = 0;
		a.prev = a.pos;
		if (!mapThing) {
			a.BeginPlay();
			if (a.bDestroyed) return a;
		}
		if (a.CountsAsKill()) level.total_monsters++;
		if (a.bCOUNTITEM) level.total_items++;
		if (a.bCOUNTSECRET) level.total_secrets++;
		return a;
	}

	static Actor spawnFromMap(Level level, ZClass type, MapThing t) {
		Actor d = (Actor) type.defaults();
		if (d.spawnState == null || level.nomonsters && d.bISMONSTER || !d.ShouldSpawn()) return null;
		double z = d.bSPAWNCEILING ? Level.ON_CEILING : d.bSPAWNFLOAT ? Level.FLOAT_RANDOM : Level.ON_FLOOR;
		Actor a = create(level, type, t.x, t.y, z, true);
		if (a == null) return null;
		if (z == Level.ON_FLOOR) a.AddZ(t.z, true);
		else if (z == Level.ON_CEILING) a.AddZ(-t.z, true);
		a.spawnPoint = new Vec3(t.x, t.y, t.z);
		a.spawnAngle = (int) t.angle;
		if (t.gravity < 0) a.gravity = -t.gravity;
		else if (t.gravity > 0) a.gravity *= t.gravity;
		else {
			a.bNOGRAVITY = true;
			a.gravity = 0;
		}
		Move.findFloorCeiling(a, Move.SAME_SECTOR | Move.ONLY_3D | Move.RESTRICT_3D);
		if (!a.bARGSDEFINED) {
			a.special = t.special;
			System.arraycopy(t.args, 0, a.args, 0, 5);
		}
		a.tid = t.id;
		a.angle = t.angle;
		if (t.alpha >= 0) a.alpha = t.alpha;
		if (t.renderStyle != null) a.renderStyle = Styles.number(t.renderStyle);
		a.scale = new Vec2(t.scaleX != 0 ? a.scale.x() * t.scaleX : a.scale.x(), t.scaleY != 0 ? a.scale.y() * t.scaleY : a.scale.y());
		if (t.pitch != 0) a.pitch = t.pitch;
		if (t.roll != 0) a.roll = t.roll;
		if (t.fillColor != 0) a.fillcolor = t.fillColor & 0xffffff;
		a.prev = a.pos;
		a.mapThing = t;
		a.BeginPlay();
		if (!a.bDestroyed) a.HandleSpawnFlags();
		if (t.health > 0) a.health = (int) (a.health * t.health);
		else a.health = -(int) t.health;
		if (t.health == 0) {
			State s = a.FindState("diefromspawn", false);
			if (s != null) a.SetState(s, true);
		} else if (t.health != 1) a.startHealth = a.health;
		return a;
	}

	private MapThing mapThing;

	public void HandleSpawnFlags() {
		MapThing t = mapThing;
		if (t == null) return;
		if (t.ambush) bAMBUSH = true;
		if (t.dormant) Combat.deactivate(this, null);
		if (t.standStill) bSTANDSTILL = true;
		if (t.friend) {
			bFRIENDLY = true;
			uncountKill();
		}
		if (t.translucent) {
			bSHADOW = true;
			renderStyle = Styles.number("translucent");
			alpha = 0.25;
		} else if (t.invisible) renderStyle = Styles.number("none");
		if (t.countSecret && !bCOUNTSECRET) {
			bCOUNTSECRET = true;
			level.total_secrets++;
		}
		if (t.noCount) {
			uncountKill();
			if (bCOUNTITEM) {
				bCOUNTITEM = false;
				level.total_items--;
			}
		}
	}

	private void uncountKill() {
		if (!bCOUNTKILL) return;
		bCOUNTKILL = false;
		level.total_monsters--;
	}

	public static Actor Spawn(ZClass type, Vec3 p, int replace) { return create(Globals.level, replace != 0 ? type.replacement() : type, p.x(), p.y(), p.z(), false); }

	public void BeginPlay() {
		if (!bDORMANT) return;
		bDORMANT = false;
		Combat.deactivate(this, null);
	}

	@Override public void PostBeginPlay() { bHANDLENODELAY = true; }

	public int SpawnHealth() {
		int h = startHealth != 0 ? startHealth : ((Actor) zclass.defaults()).health;
		// No difficulty changes the health of friends.
		if (!bISMONSTER || h == 0 || bFRIENDLY || level.skill == null) return h;
		return Math.max(1, (int) (h * level.skill.health));
	}

	public boolean CountsAsKill() { return bCOUNTKILL && !bFRIENDLY; }

	@Override public void OnDestroy() {
		if (level != null) unlink();
		super.OnDestroy();
	}

	/** Lets go of everything that no longer exists. */
	void forgetDestroyed() {
		target = alive(target);
		master = alive(master);
		tracer = alive(tracer);
		lastHeard = alive(lastHeard);
		lastEnemy = alive(lastEnemy);
		lastLookActor = alive(lastLookActor);
		alternative = alive(alternative);
		goal = alive(goal);
		blockingMobj = alive(blockingMobj);
		poisoner = alive(poisoner);
		damageSource = alive(damageSource);
		owner = alive(owner);
		inv = alive(inv);
	}

	static Actor alive(Actor a) { return a == null || a.bDestroyed ? null : a; }

	// ---- states ----

	public State FindState(Object label, boolean exact) { return label instanceof String s ? zclass.findState(s, exact) : (State) label; }

	public boolean SetState(State st, boolean nofunction) {
		do {
			if (st == null) {
				curState = null;
				Destroy();
				return false;
			}
			curState = st;
			tics = st.duration();
			// Fast monsters shorten frames marked "fast", which only happens on their own flag here.
			if (tics > 0 && st.fast && bALWAYSFAST) tics -= tics >> 1;
			bBRIGHT = st.bright;
			if (st.sprite != Sprites.KEEP2) {
				if (st.frame >= 0) frame = st.frame;
				if (st.sprite != Sprites.KEEP) sprite = st.sprite;
			}
			if (!nofunction && st.hasAction()) {
				Object r = st.run(this, this, new StateInfo(st, StateInfo.ACTOR, 0));
				if (bDestroyed) return false;
				if (r instanceof Object[] m) r = m[0];
				if (r instanceof State n) {
					st = n;
					tics = 0;
					continue;
				}
			}
			st = st.nextState;
		} while (tics == 0);
		return true;
	}

	/** Alive and able to fight. */
	boolean sentient() { return health > 0 && seeState != null; }
	/** Damage by a formula is stored as -1. */
	public boolean IsZeroDamage() { return damage == 0; }

	/** Shifts the camera away from the eyes. */
	Vec3 viewOffset = Vec3.ZERO;
	int viewFlags;
	public void SetViewPos(Vec3 offset, int flags) {
		viewOffset = offset;
		if (flags >= 0) viewFlags = flags;
	}

	public void SetIdle(boolean nofunction) {
		State s = FindState("idle", false);
		SetState(s == null ? spawnState : s, nofunction);
	}

	/** Monsters without a species of their own share the one of their oldest monster ancestor. */
	public String GetSpecies() {
		if (!species.equals("none")) return species;
		ZClass c = zclass;
		if (((Actor) c.defaults()).bISMONSTER) while (c.parent != null && c.parent.isA("actor") && ((Actor) c.parent.defaults()).bISMONSTER) c = c.parent;
		return species = c.name;
	}

	/** A charging monster ran into something. */
	public boolean Slam(Actor o) {
		if (bONLYSLAMSOLID && !o.bSOLID && !o.bSHOOTABLE) return true;
		bSKULLFLY = false;
		vel = Vec3.ZERO;
		if (health <= 0) return false;
		if (bDORMANT) {
			SetIdle(false);
			tics = -1;
			return false;
		}
		Combat.slamDamage(this, o);
		if (health <= 0) return false;
		State s = FindState("slam", false);
		if (s != null) SetState(s, false);
		else if (seeState != null && !bRETARGETAFTERSLAM) SetState(seeState, false);
		else SetIdle(false);
		return false;
	}

	public static State ResolveState(Actor self, Object invoker, StateInfo info, Object st) { return Rt.resolveState(self, invoker, info, st); }

	// ---- place ----

	public double top() { return pos.z() + height; }
	double center() { return pos.z() + height / 2; }
	/** Gravity that pulls at this actor, in map units per tic. */
	double pull() { return level.gravity * curSector.gravity * gravity * 0.00125; }

	/** Moves a thing out of the walls it stands in (FixMapthingPos). */
	private boolean offLines() {
		Sector start = level.map.sectorOfThing(pos.x(), pos.y());
		boolean moved = false;
		for (Line l : level.blockmap.lines(pos.x(), pos.y(), 0)) {
			if (l.back != null && (l.front.sector == l.back.sector || l.front.sector.floorplane.same(l.back.sector.floorplane) && l.front.sector.ceilingplane.same(l.back.sector.ceilingplane))) continue;
			if (pos.x() + radius <= l.left() || pos.x() - radius >= l.right() || pos.y() + radius <= l.bottom() || pos.y() - radius >= l.top()) continue;
			double len = Math.hypot(l.dx, l.dy), d = Math.abs((pos.x() - l.v1.x) * l.dy - (pos.y() - l.v1.y) * l.dx) / len;
			if (d >= radius) continue;
			double s = (l.back != null && l.back.sector == start ? -1 : 1) * (radius - d) / len;
			pos = new Vec3(pos.x() + s * l.dy, pos.y() - s * l.dx, pos.z());
			moved = true;
		}
		return moved;
	}

	void unlink() {
		for (Sector s : touching) s.touching.remove(this);
		touching = List.of();
		level.blockmap.unlink(this);
	}

	void link() { link(level.sectorAt(pos.x(), pos.y())); }

	private void link(Sector s) {
		curSector = s;
		if (!bNOSECTOR) {
			touching = new ArrayList<>();
			touching.add(curSector);
			for (Line l : level.blockmap.lines(pos.x(), pos.y(), radius)) if (l.cuts(pos.x(), pos.y(), radius)) {
				if (!touching.contains(l.front.sector)) touching.add(l.front.sector);
				if (l.back != null && !touching.contains(l.back.sector)) touching.add(l.back.sector);
			}
			for (Sector t : touching) t.touching.add(this);
		}
		if (!bNOBLOCKMAP) level.blockmap.link(this);
	}

	public void LinkToWorld(Object ctx) { link(); }
	public void UnlinkFromWorld(Object ctx) { unlink(); }
	public void SetXYZ(Vec3 p) { pos = p; }
	public void SetZ(double z) { pos = pos.withZ(z); }
	public void AddZ(double z, boolean moving) {
		pos = pos.plusZ(z);
		if (!moving) prev = prev.withZ(pos.z());
	}

	public void SetOrigin(Vec3 p, boolean moving) {
		unlink();
		pos = p;
		link();
		Move.findFloorCeiling(this, Move.ONLY_SPAWN_POS);
		if (!moving) prev = pos;
	}

	public void FindFloorCeiling(int flags) { Move.findFloorCeiling(this, flags); }
	public boolean TryMove(Vec2 p, int dropoff, boolean missilecheck, FCheckPosition tm) { return Move.tryMove(this, p, dropoff, null, tm == null ? new FCheckPosition() : tm, missilecheck); }
	public boolean TestMobjLocation() { return Move.fits(this); }

	/** There are no linked portals, so positions are the same seen from everywhere. */
	public Vec3 PosRelative(Sector s) { return pos; }

	@Override public void Tick() { Physics.tick(this); }

	// ---- directions and distances ----

	/** Same direction between -180 and 180. */
	static double turn(double a) {
		a %= 360;
		return a >= 180 ? a - 360 : a < -180 ? a + 360 : a;
	}

	public static double DeltaAngle(double a, double b) { return turn(b - a); }
	public static Vec2 AngleToVector(double angle, double length) { return Vec2.polar(angle, length); }
	public static Vec2 RotateVector(Vec2 v, double angle) {
		double c = Rt.cos(angle), s = Rt.sin(angle);
		return new Vec2(v.x() * c - v.y() * s, v.x() * s + v.y() * c);
	}
	public double AngleTo(Actor o, boolean absolute) { return o == null ? 0 : o.pos.xy().minus(pos.xy()).angle(); }
	public double Distance2D(Actor o) { return o == null ? 0 : o.pos.xy().minus(pos.xy()).length(); }
	public double Distance3D(Actor o) { return o == null ? 0 : o.pos.minus(pos).length(); }
	public Vec2 Vec2Offset(double x, double y, boolean absolute) { return new Vec2(pos.x() + x, pos.y() + y); }
	public Vec3 Vec3Offset(double x, double y, double z, boolean absolute) { return pos.plus(x, y, z); }
	public Vec3 Vec3Angle(double length, double a, double z, boolean absolute) { return pos.plus(length * Rt.cos(a), length * Rt.sin(a), z); }

	public void VelFromAngle(double speed, double a) { vel = vel.withXy(Vec2.polar(a == DEFAULT ? angle : a, speed == DEFAULT ? this.speed : speed)); }
	public void Vel3DFromAngle(double speed, double a, double p) { vel = new Vec3(speed * Rt.cos(p) * Rt.cos(a), speed * Rt.cos(p) * Rt.sin(a), speed * -Rt.sin(p)); }
	public void Thrust(double speed, double a) { vel = vel.withXy(vel.xy().plus(Vec2.polar(a == DEFAULT ? angle : a, speed == DEFAULT ? this.speed : speed))); }
}
