package pinkvalley.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class Sector {
	public static final int FLOOR = 0, CEILING = 1;
	/** Bits of "flags" and "moreflags". */
	public static final int FLOOR_DROP = 1, NO_FALLING_DAMAGE = 2, END_GODMODE = 256, END_LEVEL = 512, HAZARD = 1024, NO_ATTACK = 2048, EXIT1 = 4096, EXIT2 = 8192, KILL_MONSTERS = 16384, SECRET_FOUND = 1 << 30, SECRET = 1 << 31;
	public static final int HURT_MONSTERS = 4096, HARM_IN_AIR = 8192;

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
	public final Plane floorplane = Plane.floor(0), ceilingplane = Plane.ceiling(0);
	public int lightlevel = 160, special, flags, moreflags;
	public int[] tags = {};
	/** 0xRRGGBB. */
	public int lightColor = 0xffffff, fadeColor;
	public int fogDensity;
	public double gravity = 1, friction = 0xe800 / 65536.0;
	public int damageamount, damageinterval = 32, leakydamage;
	public String damagetype = "none";
	public boolean silent, hidden, water;
	/** Shows the second sky. */
	public boolean sky2;
	public final List<Line> lines = new ArrayList<>();

	// State of the running game.
	public Level level;
	public final int sectornum;
	public Vec2 centerspot = Vec2.ZERO;
	public Actor soundtarget;
	public int soundtraversed, validcount, seqtype = -1;
	public String seqname = "none";
	/** The mover working on each plane. */
	public Object floordata, ceilingdata, lightingdata;
	/** Actors whose box touches this sector. */
	public final java.util.LinkedHashSet<Actor> touching = new java.util.LinkedHashSet<>();
	/** 3D floors in this sector, from top to bottom. */
	public List<F3DFloor> ffloors = List.of();
	/** Sectors that contain a 3D floor shaped by this one. */
	public final List<Sector> attached = new ArrayList<>();
	/** Movement carried on to actors standing here, in map units per tic. */
	public double scrollX, scrollY;

	public Sector(int index) {
		this.index = index;
		sectornum = index;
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
		floorplane.set(0, 0, 1, -f);
		ceilingplane.set(0, 0, -1, c);
	}

	public Plane plane(int p) { return p == FLOOR ? floorplane : ceilingplane; }
	/** Without portals or fake floors these are the planes themselves. */
	public Sector GetHeightSec() { return null; }
	public Object[] LowestFloorAt(Vec2 a) { return new Object[] {floorplane.z(a.x(), a.y()), this}; }
	public static double CenterFloor(Sector self) { return self.floorplane.z(self.centerspot.x(), self.centerspot.y()); }
	public static double CenterCeiling(Sector self) { return self.ceilingplane.z(self.centerspot.x(), self.centerspot.y()); }
	public static int Index(Sector self) { return self.index; }
	public static String GetTexture(Sector self, int pos) { return self.surface[pos].texture; }
	public static int GetLightLevel(Sector self) { return self.lightlevel; }
	public static void SetLightLevel(Sector self, int v) { self.lightlevel = Math.clamp(v, 0, 255); }
}
