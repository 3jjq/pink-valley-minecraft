package pinkvalley.script;

/** Tells an action which state called it, and for which weapon layer. */
public final class StateInfo {
	public static final int ACTOR = 0, SPRITE = 1, CHAIN = 2;
	public State mCallingState;
	public int mStateType, mPSPIndex;

	public StateInfo(State state, int type, int layer) {
		mCallingState = state;
		mStateType = type;
		mPSPIndex = layer;
	}
}
