package pinkvalley.core;

/** A solid or liquid floor inside another sector, shaped by its model sector. */
public final class F3DFloor {
	public Plane bottom, top;
	public int flags, alpha;
	public Line master;
	public Sector model, target;
}
