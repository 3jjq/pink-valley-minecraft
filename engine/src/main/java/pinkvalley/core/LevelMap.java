package pinkvalley.core;

/** Static geometry of a level as loaded. The simulation changes sector planes, textures and light in place. */
public final class LevelMap {
	public final String name;
	public Vertex[] vertices;
	public Line[] lines;
	public Side[] sides;
	public Sector[] sectors;
	public MapThing[] things;
	/** Compiled ACS, or null. */
	public byte[] behavior;
	public Bsp bsp;

	public LevelMap(String name) {
		this.name = name;
	}

	public Sector sectorAt(double x, double y) {
		Bsp.Leaf l = bsp.leafAt(x, y);
		return l.sector;
	}
}
