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

	public Sector sectorAt(double x, double y) { return sector(bsp.leafAt(x, y), x, y); }
	Sector sectorOfThing(double x, double y) { return sector(bsp.leafOfThing(x, y), x, y); }

	private Sector sector(Bsp.Leaf l, double x, double y) {
		if (l.sector != null) return l.sector;
		// Behind the walls the nearest room counts, because GZDoom's nodes know no empty space either.
		if (l.nearest == null) {
			double best = Double.MAX_VALUE;
			for (Line n : lines) {
				double d = n.nearest(x, y).minus(new Vec2(x, y)).lengthSquared();
				if (d >= best) continue;
				best = d;
				l.nearest = n.front.sector;
			}
		}
		return l.nearest;
	}
}
