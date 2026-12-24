package pinkvalley.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class Sector {
	public static final int FLOOR = 0, CEILING = 1;

	/** Texture placement and light of one plane. */
	public static final class Surface {
		public String texture = "-";
		/** Height the textures and movers use; the slope itself is in the plane. */
		public double height;
		public double panX, panY, scaleX = 1, scaleY = 1, angle, alpha = 1;
		public int light;
		public boolean absoluteLight;
		public int glowColor = -1;
		public double glowHeight;
	}

	public final int index;
	public final Surface[] surface = {new Surface(), new Surface()};
	public final Plane floor = Plane.floor(0), ceiling = Plane.ceiling(0);
	public int light = 160, special;
	public int[] tags = {};
	/** 0xRRGGBB. */
	public int lightColor = 0xffffff, fadeColor;
	public int fogDensity;
	public double gravity = 1, friction = 0xe800 / 65536.0;
	public int damage, damageInterval = 32, leakiness;
	public String damageType = "None";
	public boolean silent, hidden, water;
	public final List<Line> lines = new ArrayList<>();

	public Sector(int index) {
		this.index = index;
	}

	public boolean hasTag(int t) {
		if (t == 0) return tags.length == 0 || contains(0);
		return contains(t);
	}

	private boolean contains(int t) {
		for (int i : tags) if (i == t) return true;
		return false;
	}

	public void addTag(int t) {
		if (contains(t)) return;
		tags = Arrays.copyOf(tags, tags.length + 1);
		tags[tags.length - 1] = t;
	}

	public void setHeights(double f, double c) {
		surface[FLOOR].height = f;
		surface[CEILING].height = c;
		floor.set(0, 0, 1, -f);
		ceiling.set(0, 0, -1, c);
	}
}
