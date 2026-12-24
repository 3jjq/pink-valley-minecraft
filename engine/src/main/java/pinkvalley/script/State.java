package pinkvalley.script;

import java.lang.invoke.MethodHandle;
import java.util.List;

/** One frame of an actor's animation. */
public final class State {
	/** What an action returns when it could have jumped but did not. */
	public static final Object NO_JUMP = new Object();

	public ZClass owner;
	public int index;
	/** See {@link Sprites}. */
	public int sprite;
	/** 0 for A, or -1 for "#" (keep). */
	public int frame, tics, ticsMax = -1, offX, offY;
	public boolean bright, fast, slow, noDelay, canRaise;
	public List<String> lights = List.of();
	public State nextState;
	int actionId = -1;
	private MethodHandle action;

	/** Runs the action. Result: null, NO_JUMP, a State, a Boolean, or an array of State and Boolean. */
	public Object run(Object self, Object invoker, StateInfo info) {
		if (actionId < 0) return null;
		try {
			if (action == null) action = owner.stateAction(actionId);
			return (Object) action.invokeExact(self, invoker, info);
		} catch (RuntimeException | Error e) {
			throw e;
		} catch (Throwable e) {
			throw new IllegalStateException(e);
		}
	}

	public boolean InStateSequence(State base) { return pinkvalley.core.Actor.InStateSequence(this, base); }
	public boolean ValidateSpriteFrame() { return true; }

	public boolean hasAction() { return actionId >= 0; }
	/** Tics() is random when the script gives a range. */
	public int duration() { return ticsMax < 0 ? tics : Rng.random("statetics", tics, ticsMax); }
	/** The state n frames further in the same class. */
	public State plus(int n) { return index + n < owner.states.size() ? owner.states.get(index + n) : null; }
	@Override public String toString() { return owner.displayName + "." + index + " " + Sprites.name(sprite) + (char) ('A' + frame); }
}
