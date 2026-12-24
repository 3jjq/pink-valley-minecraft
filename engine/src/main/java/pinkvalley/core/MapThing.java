package pinkvalley.core;

public final class MapThing {
	public double x, y, z, angle, pitch, roll;
	public int id, type, special;
	public final int[] args = new int[5];
	/** Bit n is set when the thing appears on skill n+1. */
	public int skills, classes;
	public boolean ambush, dormant, single, friend, standStill, invisible, translucent, noCount, countSecret;
	public double gravity = 1, health = 1, alpha = -1, scaleX = 1, scaleY = 1;
	public int fillColor;
	public String renderStyle;
}
