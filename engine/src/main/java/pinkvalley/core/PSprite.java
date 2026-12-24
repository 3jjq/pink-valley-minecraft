package pinkvalley.core;

import pinkvalley.script.Scripts;
import pinkvalley.script.Sprites;
import pinkvalley.script.State;
import pinkvalley.script.StateInfo;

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

	static final int HANDS = -1, WEAPON = 1, FLASH = 1000, TARGET_CENTER = Integer.MAX_VALUE - 2;
	/** Everything that says the weapon may do something. A_WeaponReady sets it again. */
	private static final int READY = 1 | 2 | 4 | 8 | 32 | 64 | 256 | 512 | 1024 | 2048;

	static PSprite find(PlayerInfo p, int id) {
		if (id != 0) for (PSprite s = p.psprites; s != null; s = s.next) if (s.iD == id) return s;
		return null;
	}

	static PSprite get(PlayerInfo p, int id) {
		Actor c = id >= TARGET_CENTER ? p.mo == null ? null : p.mo.FindInventory(Scripts.current.find("powertargeter"), true) : id == HANDS ? p.mo : Actor.alive(p.readyWeapon);
		if (c == null || id == 0) return null;
		PSprite s = find(p, id);
		Actor before = null;
		if (s == null) {
			s = (PSprite) Scripts.current.get("psprite").create();
			s.owner = p;
			s.iD = id;
			s.alpha = 1;
			s.processPending = true;
			s.scale = s.baseScale = new Vec2(1, 1);
			PSprite prev = null, next = p.psprites;
			while (next != null && next.iD < id) {
				prev = next;
				next = next.next;
			}
			s.next = next;
			if (prev == null) p.psprites = s;
			else prev.next = s;
		} else before = s.caller;
		if (c.zclass.isA("weapon")) s.baseScale = new Vec2(c.weaponScaleX, c.weaponScaleY);
		s.caller = c;
		if (c != before) {
			boolean aim = id >= TARGET_CENTER;
			s.bAddWeapon = s.bAddBob = s.bPivotPercent = !aim;
			s.bCVarFast = s.bPowDouble = true;
			s.bFlip = s.bMirror = s.bPlayerTranslated = s.bInterpolate = false;
			if (id == HANDS) {
				s.curState = null;
				s.y = 32;
			}
			s.firstTic = true;
		}
		return s;
	}

	static void set(PlayerInfo p, int id, State st, boolean pending) {
		PSprite s = get(p, id);
		if (s != null) s.SetState(st, pending);
	}

	public void SetState(State st, boolean pending) {
		if (iD == WEAPON) owner.weaponState &= ~READY;
		processPending = pending;
		do {
			if (st == null) {
				Destroy();
				return;
			}
			curState = st;
			if (st.sprite != Sprites.KEEP2) {
				if (st.frame >= 0) frame = st.frame;
				if (st.sprite != Sprites.KEEP) sprite = st.sprite;
			}
			tics = st.duration();
			if (iD != FLASH) {
				if (st.offX != 0) oldx = x = st.offX;
				if (st.offY != 0) oldy = y = st.offY;
			}
			if (owner.mo != null && st.hasAction()) {
				Object r = st.run(owner.mo, caller, new StateInfo(st, StateInfo.SPRITE, iD));
				if (bDestroyed) return;
				if (r instanceof Object[] m) r = m[0];
				if (r instanceof State n) {
					st = n;
					tics = 0;
					continue;
				}
				if (curState == null) {
					Destroy();
					return;
				}
			}
			st = curState.nextState;
		} while (tics == 0);
	}

	@Override public void OnDestroy() {
		PSprite prev = null;
		for (PSprite s = owner == null ? null : owner.psprites; s != null; prev = s, s = s.next) if (s == this) {
			if (prev == null) owner.psprites = next;
			else prev.next = next;
			break;
		}
	}

	/** Written in the scripts. */
	public void Tick() {}
	public void ResetInterpolation() {}
}
