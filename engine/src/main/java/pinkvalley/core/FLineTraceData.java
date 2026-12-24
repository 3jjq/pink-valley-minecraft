package pinkvalley.core;

/** Result of LineTrace. */
public class FLineTraceData {
	public Actor hitActor;
	public Line hitLine;
	public Sector hitSector;
	public F3DFloor hit3DFloor;
	public String hitTexture = "-";
	public Vec3 hitLocation = Vec3.ZERO, hitDir = Vec3.ZERO;
	public double distance;
	public int numPortals, lineSide, linePart, sectorPlane, hitType;
}
