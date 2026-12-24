package pinkvalley.core;

public final class Vertex {
	public final double x, y;
	/** Heights for triangular slopes; NaN when unset. */
	public double zFloor = Double.NaN, zCeiling = Double.NaN;

	public Vertex(double x, double y) {
		this.x = x;
		this.y = y;
	}
}
