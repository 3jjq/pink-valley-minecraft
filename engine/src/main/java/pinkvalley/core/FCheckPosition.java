package pinkvalley.core;

/** Result of a position check. */
public class FCheckPosition {
	public Actor thing, stepthing;
	public Vec3 pos = Vec3.ZERO;
	public Sector cursector, floorsector, ceilingsector;
	public double floorz, ceilingz, dropoffz;
	public String floorpic = "-", ceilingpic = "-";
	public int floorterrain, portalgroup, pushTime;
	public boolean touchmidtex, abovemidtex, floatok, fromPMove, doRipping, portalstep;
	public Line ceilingline;
	/** Actors a ripping missile already went through on this move. */
	final java.util.Set<Actor> ripped = new java.util.HashSet<>();
}
