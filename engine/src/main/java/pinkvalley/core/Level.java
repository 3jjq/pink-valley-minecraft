package pinkvalley.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import pinkvalley.loader.GameData;
import pinkvalley.loader.MapInfo;
import pinkvalley.loader.MapLoader;
import pinkvalley.script.Scripts;
import pinkvalley.script.ZClass;

/** The running level: the map, everything that acts in it, and the order of a tic. */
public class Level {
	/** Heights that mean "on the floor", "at the ceiling" and "anywhere between". */
	public static final double ON_FLOOR = -2147483648.0, ON_CEILING = 2147483647.0, FLOAT_RANDOM = ON_CEILING - 1;
	private static final int FIRST_THINKING = 32, STATS = 128;
	private static final int PLANE_ALIGN = 181, SET_PORTAL = 156, SET_3D_FLOOR = 160;

	public final LevelMap map;
	public final MapInfo.MapDef info;
	public final MapInfo.Skill skill;
	final Blockmap blockmap;
	/** Things that could not be spawned, for the tests. */
	public final List<String> problems = new ArrayList<>();

	// Read by the scripts under these names.
	public int time, maptime, totaltime, total_monsters, killed_monsters, total_items, found_items, total_secrets, found_secrets;
	public int compatflags, compatflags2, airsupply = 20 * 35;
	public double gravity = 800, aircontrol = 1 / 256.0, airfriction = 1;
	public boolean allowrespawn, nomonsters, frozen;
	public String deathsequence = "none", mapname, levelname, nextmap, nextsecretmap;

	@SuppressWarnings("unchecked")
	private final ArrayList<Thinker>[] thinkers = new ArrayList[STATS], fresh = new ArrayList[STATS];

	/** Fog strength of the level, of places under the sky, and of the sky itself; 0 = GZDoom's default. */
	public int fogDensity, outsideFogDensity, skyFog;
	public String sky1 = "SKY1", sky2 = "SKY1";
	/** The map asks for a save. */
	public boolean autosave;
	/** Moving walls. */
	public List<Poly> polys = List.of();
	/** The map's scripts, or null. */
	Acs acs;

	public Level(LevelMap map, MapInfo.MapDef info, MapInfo.Skill skill) {
		this.map = map;
		this.info = info;
		this.skill = skill;
		mapname = map.name;
		levelname = info == null ? "" : info.title;
		nextmap = info == null || info.next == null ? "" : info.next;
		nextsecretmap = info == null || info.secretNext == null ? "" : info.secretNext;
		for (int i = 0; i < STATS; i++) {
			thinkers[i] = new ArrayList<>();
			fresh[i] = new ArrayList<>();
		}
		for (Sector s : map.sectors) {
			s.level = this;
			double l = Double.MAX_VALUE, b = l, r = -l, t = -l;
			for (Line n : s.lines) {
				l = Math.min(l, n.left());
				r = Math.max(r, n.right());
				b = Math.min(b, n.bottom());
				t = Math.max(t, n.top());
			}
			if (!s.lines.isEmpty()) s.centerspot = new Vec2((l + r) / 2, (b + t) / 2);
		}
		cornerSlopes();
		slopes();
		blockmap = new Blockmap(map);
		floors3d();
		portals();
		for (Sector s : map.sectors) F3DFloor.recalculate(s);
		polys = Poly.load(this);
	}

	void problem(String s) { if (!problems.contains(s)) problems.add(s); }

	/** Actors with a map number, the newest first. */
	List<Actor> withTid(int tid) {
		List<Actor> l = new ArrayList<>();
		if (tid != 0) for (Actor a : actors()) if (a.tid == tid) l.add(a);
		return l.reversed();
	}

	private void hurts(Sector s, int amount, int interval, int leak, String type) {
		if (s.damageamount != 0) return;
		s.damageamount = amount;
		s.damageinterval = interval;
		s.leakydamage = leak;
		s.damagetype = type;
	}

	/** Sector types and scrolling walls. */
	private void sectorTypes() {
		for (Sector s : map.sectors) {
			if ((s.special & 0x400) != 0) {
				s.flags |= Sector.SECRET | Sector.SECRET_FOUND;
				total_secrets++;
			}
			switch (s.special & 0x300) {
				case 0x100 -> hurts(s, 5, 32, 0, "fire");
				case 0x200 -> hurts(s, 10, 32, 0, "slime");
				case 0x300 -> hurts(s, 20, 32, 5, "slime");
				default -> {}
			}
			s.special &= 255;
			switch (s.special) {
				// 87 = counts as outside for the fog.
				case 0, 87 -> {}
				case 80 -> hurts(s, 20, 32, 5, "slime");
				case 81 -> add(new Movers.FireFlicker(s));
				case 115 -> hurts(s, Combat.TELEFRAG, 1, 256, "instantdeath");
				case 200 -> s.sky2 = true;
				case 203 -> add(new Movers.Scroller(s, false, 0, 2));
				default -> problem("sector type " + s.special + " is not supported");
			}
			if (s.special == 80 || s.special == 115 || s.special == 200) s.special = 0;
		}
		for (Line l : map.lines) if (l.special == 100 || l.special == 101) add(new Movers.Scroller(l.front, l.args[1] <= 0 || l.args[1] > 7 ? 7 : l.args[1], (l.special == 100 ? l.args[0] : -l.args[0]) / 64.0, 0));
	}

	// ---- map setup ----

	/** Corner heights tilt triangular rooms (SetSlopesFromVertexHeights). */
	private void cornerSlopes() {
		for (Sector s : map.sectors) {
			if (s.lines.size() != 3) continue;
			Line l = s.lines.get(0), m = s.lines.get(1);
			Vertex a = l.v1, b = l.v2, c = m.v1 == a || m.v1 == b ? m.v2 : m.v1;
			for (int p = 0; p < 2; p++) {
				double[] z = p == 0 ? new double[] {a.zFloor, b.zFloor, c.zFloor} : new double[] {a.zCeiling, b.zCeiling, c.zCeiling};
				if (Double.isNaN(z[0]) && Double.isNaN(z[1]) && Double.isNaN(z[2])) continue;
				for (int i = 0; i < 3; i++) if (Double.isNaN(z[i])) z[i] = s.surface[p].height;
				Vec3 n = new Vec3(a.x - c.x, a.y - c.y, z[0] - z[2]).cross(new Vec3(b.x - c.x, b.y - c.y, z[1] - z[2]));
				if (n.x() == 0 && n.y() == 0 && n.z() == 0) continue;
				n = n.unit();
				if (n.z() < 0 && p == 0 || n.z() > 0 && p == 1) n = n.times(-1);
				s.plane(p).set(n.x(), n.y(), n.z(), -n.x() * c.x - n.y() * c.y - n.z() * z[2]);
			}
		}
	}

	private void slopes() {
		for (Line l : map.lines) {
			if (l.special != PLANE_ALIGN) continue;
			l.special = 0;
			if (l.back == null) continue;
			for (int p = 0; p < 2; p++) {
				int bits = l.args[p] & 3;
				if (p == 1 && bits == 0) bits = l.args[0] >> 2 & 3;
				if (bits == 1) align(l.front.sector, l, p);
				else if (bits == 2) align(l.back.sector, l, p);
			}
		}
	}

	/** Tilts a plane from the neighbour's height at the line to its own height at the corner furthest away. */
	private static void align(Sector s, Line l, int p) {
		double best = 0;
		Vertex far = s.lines.getFirst().v1;
		for (Line n : s.lines) for (int i = 0; i < 2; i++) {
			Vertex v = i == 0 ? n.v1 : n.v2;
			double d = Math.abs((l.v1.y - v.y) * l.dx - (l.v1.x - v.x) * l.dy);
			if (d > best) { best = d; far = v; }
		}
		Sector other = l.front.sector == s ? l.back.sector : l.front.sector;
		double from = s.surface[p].height, to = other.surface[p].height;
		Vec3 n = new Vec3(l.dx, l.dy, 0).cross(new Vec3(far.x - l.v1.x, far.y - l.v1.y, from - to)).unit();
		if (n.z() < 0 && p == 0 || n.z() > 0 && p == 1) n = n.times(-1);
		s.plane(p).set(n.x(), n.y(), n.z(), -n.x() * l.v1.x - n.y() * l.v1.y - n.z() * to);
	}

	private void floors3d() {
		for (Line l : map.lines) {
			if (l.special != SET_3D_FLOOR) continue;
			l.special = 0;
			int tag = l.args[0];
			if ((l.args[1] & 8) != 0) l.addId(l.args[4]);
			else tag += 256 * l.args[4];
			int kind = l.args[1] & ~8, extra = l.args[2], alpha = l.args[3];
			int f = F3DFloor.EXISTS | F3DFloor.RENDERALL | switch (kind & 3) {
				case 1 -> F3DFloor.SOLID;
				case 2 -> F3DFloor.SWIMMABLE | F3DFloor.BOTHPLANES | F3DFloor.ALLSIDES | F3DFloor.SHOOTTHROUGH | F3DFloor.SEETHROUGH;
				case 3 -> F3DFloor.SHOOTTHROUGH | F3DFloor.SEETHROUGH;
				default -> 0;
			};
			if ((kind & 4) != 0) f |= F3DFloor.ALLSIDES | F3DFloor.BOTHPLANES;
			if ((kind & 16) != 0) f ^= F3DFloor.SEETHROUGH;
			if ((kind & 32) != 0) f ^= F3DFloor.SHOOTTHROUGH;
			int[][] bits = {{1, F3DFloor.NOSHADE}, {2, F3DFloor.DOUBLESHADOW}, {4, F3DFloor.FOG}, {8, F3DFloor.THINFLOOR}, {16, F3DFloor.UPPERTEXTURE}, {32, F3DFloor.LOWERTEXTURE},
				{64, F3DFloor.ADDITIVETRANS | F3DFloor.TRANSLUCENT}, {512, F3DFloor.FADEWALLS}, {1024, F3DFloor.RESET}, {2048, F3DFloor.NODAMAGE}};
			for (int[] b : bits) if ((extra & b[0]) != 0) f |= b[1];
			if ((extra & 128) != 0 && (f & F3DFloor.SOLID) == 0) f |= F3DFloor.FLOOD | F3DFloor.SEETHROUGH | F3DFloor.SHOOTTHROUGH;
			if (alpha == 0) f &= ~F3DFloor.RENDERALL;
			else if (alpha != 255) f |= F3DFloor.TRANSLUCENT;
			for (Sector s : map.sectors) if (s.hasTag(tag)) F3DFloor.add(s, l.front.sector, l, f, alpha);
		}
	}

	private void portals() {
		for (Line l : map.lines) {
			if (l.special != SET_PORTAL || l.args[2] < 0 || l.args[2] > 3) continue;
			for (Line d : map.lines) if (d != l && d.hasId(l.args[0])) {
				l.portalTarget = d;
				break;
			}
			l.portalAlign = l.args[3] >= 0 && l.args[3] <= 2 ? l.args[3] : 0;
			// An interactive portal cannot change heights, GZDoom makes it a teleporting one.
			l.portalType = l.args[2] == 2 && l.portalAlign != 0 ? 1 : l.args[2];
			// Without room behind it there is nothing to walk through.
			if (l.back == null) l.portalType = 0;
		}
		// A linked portal (3) whose partner isn't one works as a normal one, or as a teleporter when the partner leads elsewhere.
		for (Line l : map.lines) if (l.portalType == 3 && l.portalTarget != null) {
			if (l.portalTarget.portalTarget != l) l.portalType = 1;
			else if (l.portalTarget.portalType != 3) l.portalType = 2;
		}
	}

	// ---- things ----

	/** What an editor number stands for: a class or a "$" name, with fixed arguments. */
	private static Map<Integer, String[]> numbers(MapInfo mi) {
		Map<Integer, String[]> m = new HashMap<>();
		for (String l : Scripts.resource("doomednums.txt").strip().split("\n")) {
			String[] p = l.split(" ");
			m.put(Integer.parseInt(p[0]), java.util.Arrays.copyOfRange(p, 1, p.length));
		}
		for (ZClass c : Scripts.current.all()) if (c.edNum > 0) m.put(c.edNum, new String[] {c.name});
		mi.edNums.forEach((k, v) -> m.put(k, new String[] {v}));
		return m;
	}

	/** Puts everything into the level that the map lists for this difficulty. */
	public void spawnThings(MapInfo mi) {
		Map<Integer, String[]> numbers = numbers(mi);
		for (MapThing t : map.things) spawnThing(t, numbers.get(t.type));
	}

	private void spawnThing(MapThing t, String[] what) {
		if (t.type == 0 || t.type == -1) return;
		if (what == null) {
			problems.add("unknown thing " + t.type + " at " + t.x + ", " + t.y);
			return;
		}
		for (int i = 1; i < what.length && i <= 5; i++) t.args[i - 1] = Integer.parseInt(what[i]);
		String n = what[0].toLowerCase(java.util.Locale.ROOT);
		if (n.equals("$player1start")) {
			if (t.args[0] == 0) start = t;
			return;
		}
		if (n.startsWith("$player") || n.equals("$deathmatchstart") || n.startsWith("$poly")) return;
		if (!t.single || (t.skills & 1 << skill.spawnFilter - 1) == 0) return;
		if (n.startsWith("$") || n.equals("none")) {
			if (n.equals("$sseqoverride")) map.sectorAt(t.x, t.y).seqtype = t.args[0] == 255 ? -1 : t.args[0];
			else if (!n.equals("none")) problems.add("thing " + n + " is not supported");
			return;
		}
		ZClass c = Scripts.current.find(n);
		if (c == null) {
			problems.add("thing " + t.type + " has the unknown class " + n);
			return;
		}
		Actor.spawnFromMap(this, c.replacement(), t);
	}

	/** Set when the level is over: the map to go to. */
	public String leaveTo;
	void exit(boolean secret, int position) { if (leaveTo == null) leaveTo = secret && !nextsecretmap.isEmpty() ? nextsecretmap : nextmap; }

	// Called by the scripts.
	public int ExecuteSpecial(int special, Actor by, Line l, boolean side, int a, int b, int c, int d, int e) { return Specials.run(special, l, by, side, a, b, c, d, e); }
	public boolean IsFreelookAllowed() { return true; }
	public boolean IsJumpingAllowed() { return info == null || !info.noJump; }
	public boolean IsCrouchingAllowed() { return true; }

	/** Where the player begins. */
	public MapThing start;

	// ---- thinkers ----

	void add(Thinker t) {
		t.level = this;
		t.justSpawned = t.statnum >= FIRST_THINKING;
		(t.justSpawned ? fresh : thinkers)[t.statnum].add(t);
	}

	void changeStat(Thinker t, int n) {
		for (var lists : List.of(thinkers, fresh)) {
			int i = lists[t.statnum].lastIndexOf(t);
			// Only emptied, because the list may be in the middle of a tic.
			if (i >= 0) lists[t.statnum].set(i, null);
		}
		t.statnum = n;
		if (n < FIRST_THINKING) t.justSpawned = false;
		(t.justSpawned ? fresh : thinkers)[n].add(t);
	}

	/** Takes over something that already acted in another level. */
	void adopt(Thinker t) {
		t.level = this;
		t.justSpawned = false;
		thinkers[t.statnum].add(t);
	}

	/** All thinkers in the order they act. A copy, so the level may change meanwhile. */
	public List<Thinker> all(int stat) {
		List<Thinker> l = new ArrayList<>();
		for (int i = 0; i < STATS; i++) if (stat >= STATS || i == stat) for (var lists : List.of(thinkers, fresh)) for (Thinker t : lists[i]) if (t != null && !t.bDestroyed) l.add(t);
		return l;
	}

	public List<Actor> actors() {
		List<Actor> l = new ArrayList<>();
		for (Thinker t : all(STATS)) if (t instanceof Actor a) l.add(a);
		return l;
	}

	/** Gets errors of single actors. Without it they stop the game. */
	Consumer<Throwable> onError;

	private void guard(Thinker t, Runnable r) {
		if (onError == null) {
			r.run();
			return;
		}
		try {
			r.run();
		} catch (RuntimeException | Error e) {
			onError.accept(e);
			t.Destroy();
		}
	}

	/** Loads a map and makes it the running level. Set Globals.players[0] to null first for a new game. "onError" may be null: then errors are thrown. */
	public static Level open(GameData data, MapInfo mi, String map, MapInfo.Skill skill, Consumer<Throwable> onError) {
		Level l = Globals.level = new Level(new MapLoader().load(data, map), mi.maps.get(map), skill);
		l.onError = onError;
		Events.start(mi);
		l.start(mi);
		return l;
	}

	/** Leaves this level: loads the map in "leaveTo" and takes the player along. */
	public Level next(GameData data, MapInfo mi) {
		Actor a = Globals.players[0].mo;
		// 2 = the levels are not connected, so keys and powers stay behind.
		a.PlayerFinishLevel(2, 0);
		a.unlink();
		Level l = Globals.level = new Level(new MapLoader().load(data, leaveTo), mi.maps.get(leaveTo), skill);
		l.onError = onError;
		l.totaltime = totaltime;
		Events.start(mi);
		l.start(mi, a);
		return l;
	}

	/** Fills the level and starts the player in it. */
	public void start(MapInfo mi) { start(mi, null); }

	private void start(MapInfo mi, Actor traveller) {
		if (map.behavior != null) add(acs = new Acs(this, map.behavior));
		Map<Integer, String[]> numbers = numbers(mi);
		for (MapThing t : map.things) {
			String[] what = numbers.get(t.type);
			try {
				if (what != null && what[0].equalsIgnoreCase("$player1start") && start == null) {
					start = t;
					Players.spawn(this, mi.playerClasses.getFirst(), t, traveller);
					if (acs != null) acs.startAll(Acs.ENTER, Globals.players[0].mo);
				} else spawnThing(t, what);
			} catch (RuntimeException | Error e) {
				if (onError == null) throw e;
				onError.accept(e);
			}
		}
		sectorTypes();
		if (acs != null) {
			acs.startAll(Acs.OPEN, null);
		}
	}

	private int run(ArrayList<Thinker> list, ArrayList<Thinker> settled) {
		int n = 0;
		for (int i = 0; i < list.size(); i++) {
			Thinker t = list.get(i);
			if (t == null || t.bDestroyed) continue;
			n++;
			if (t.justSpawned) {
				if (settled != null) {
					list.set(i, null);
					settled.add(t);
				}
				guard(t, t::PostBeginPlay);
			}
			if (!t.bDestroyed) {
				guard(t, t::Tick);
				t.justSpawned = false;
			}
		}
		if (settled != null) list.clear();
		else list.removeIf(t -> t == null || t.bDestroyed);
		return n;
	}

	/** One 35th of a second. */
	public void tick() {
		for (Actor a : actors()) {
			a.prev = a.pos;
			a.prevAngle = a.angle;
			a.prevPitch = a.pitch;
		}
		PlayerInfo p = Globals.players[0];
		for (PSprite s = p == null ? null : p.psprites; s != null; s = s.next) {
			s.processPending = true;
			s.ResetInterpolation();
		}
		if (p != null && p.mo != null) guard(p.mo, () -> Players.think(p));
		for (Sector s : map.sectors) s.scrollX = s.scrollY = 0;
		for (int i = FIRST_THINKING; i < STATS; i++) run(thinkers[i], null);
		int n;
		do {
			n = 0;
			for (int i = FIRST_THINKING; i < STATS; i++) n += run(fresh[i], thinkers[i]);
		} while (n > 0);
		for (Actor a : actors()) a.forgetDestroyed();
		time++;
		maptime++;
		totaltime++;
	}

	// ---- places ----

	public Sector sectorAt(double x, double y) { return map.sectorAt(x, y); }
}
