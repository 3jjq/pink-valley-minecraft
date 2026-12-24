package pinkvalley.core;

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
	public ZObject bot, weapons;
	public String logText = "";
	public final UserCmd cmd = new UserCmd(), original_cmd = new UserCmd();
	public final int number;

	public PlayerInfo(int number) { this.number = number; }
}
