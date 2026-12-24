package pinkvalley.core;

import pinkvalley.script.State;
import pinkvalley.script.ZClass;

/** Player state that outlives the pawn. */
public class PlayerInfo {
	public Actor mo, readyWeapon, pendingWeapon, poisoner, attacker, premorphWeapon, camera, mUSINFOactor, conversationNPC, conversationPC;
	public int playerstate, buttons, original_oldbuttons, turnticks, oldbuttons, health, inventorytics, currentPlayerClass, fragcount, lastkilltime, multicount, spreecount;
	public int weaponState, cheats, timefreezer, refire, inconsistent, killcount, itemcount, secretcount, damagecount, bonuscount, hazardcount, hazardinterval, poisoncount;
	public int extralight, fixedcolormap, fixedlightlevel, morphtics, morphStyle, chickenPeck, jumpTics, respawn_time, air_finished, mUSINFOtics, crouching, crouchdir;
	public int i;
	public ZClass cls, morphedPlayerClass, morphExitFlash;
	public double desiredFOV, fOV, viewz, viewheight, deltaviewheight, bob, blendR, blendG, blendB, blendA, minPitch, maxPitch, crouchfactor, crouchoffset, crouchviewdelta;
	public double conversationNPCAngle;
	public Vec2 vel = Vec2.ZERO;
	public boolean centering, attackdown, usedown, waiting, onground, settings_controller, conversationFaceTalker;
	public int[] frags = new int[8];
	public PSprite psprites;
	public String hazardtype = "none", poisontype = "none", poisonpaintype = "none", lastDamageType = "none";
	public ZObject bot;
	public WeaponSlots weapons;
	public String logText = "";
	public final UserCmd cmd = new UserCmd(), original_cmd = new UserCmd();
	public final int number;

	public PlayerInfo(int number) { this.number = number; }

	// Called by the scripts. The bob values are GZDoom's defaults, which the reference setup keeps.
	public void SendPitchLimits() {}
	public double GetMoveBob() { return 0.25; }
	public double GetStillBob() { return 0; }
	public double GetWBobSpeed() { return 1; }
	public double GetWBobFire() { return 0; }
	public boolean GetNeverSwitch() { return false; }
	public boolean GetClassicFlight() { return false; }
	public void PoisonDamage(Actor source, int damage, boolean pain) { Players.poisonDamage(this, source, damage, pain); }
	public void SetPSprite(int id, State s, boolean pending) { PSprite.set(this, id, s, pending); }
	public PSprite FindPSprite(int id) { return PSprite.find(this, id); }
	public PSprite GetPSprite(int id) { return PSprite.get(this, id); }
}
