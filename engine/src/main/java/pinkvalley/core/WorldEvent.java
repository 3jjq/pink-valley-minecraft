package pinkvalley.core;

/** What an event handler is told. */
public class WorldEvent {
	public boolean isSaveGame, isReopen, shouldActivate = true;
	public String nextMap = "", damageType = "none";
	public Actor thing, inflictor, damageSource;
	public int damage, damageFlags, activationType;
	public double damageAngle;
	public Line activatedLine;
}
