package pinkvalley.core;

public final class Side {
	public static final int TOP = 0, MID = 1, BOTTOM = 2;

	public final int index;
	public Sector sector;
	public Line line;
	public final String[] texture = {"-", "-", "-"};
	public final double[] offsetX = new double[3], offsetY = new double[3];
	public final double[] scaleX = {1, 1, 1}, scaleY = {1, 1, 1};
	/** Relative light for the whole side, then for each part. */
	public int light;
	public final int[] partLight = new int[3];
	public boolean clipMid;

	public Side(int index) {
		this.index = index;
	}
}
