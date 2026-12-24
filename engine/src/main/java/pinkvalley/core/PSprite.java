package pinkvalley.core;

import pinkvalley.script.State;

/** One layer of the weapon picture. */
public class PSprite extends ZObject {
	public State curState;
	public Actor caller;
	public PSprite next;
	public PlayerInfo owner;
	public int sprite, frame, iD, hAlign, vAlign, tics, translation, n;
	public boolean processPending, firstTic, interpolateTic, bAddWeapon, bAddBob, bPowDouble, bCVarFast, bFlip, bMirror, bPlayerTranslated, bPivotPercent, bInterpolate;
	public double x, y, oldx, oldy, rotation, alpha;
	public Vec2 baseScale = Vec2.ZERO, pivot = Vec2.ZERO, scale = Vec2.ZERO, coord0 = Vec2.ZERO, coord1 = Vec2.ZERO, coord2 = Vec2.ZERO, coord3 = Vec2.ZERO;

	/** Written in the scripts. */
	public void Tick() {}
	public void ResetInterpolation() {}
}
