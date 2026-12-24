package pinkvalley.core;

/** Input of one tic, in the units of the engine. */
public class UserCmd {
	public int buttons, pitch, yaw, roll, forwardmove, sidemove, upmove;

	void set(UserCmd c) {
		buttons = c.buttons;
		pitch = c.pitch;
		yaw = c.yaw;
		roll = c.roll;
		forwardmove = c.forwardmove;
		sidemove = c.sidemove;
		upmove = c.upmove;
	}
}
