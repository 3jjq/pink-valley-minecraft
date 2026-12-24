package pinkvalley.view;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import pinkvalley.core.Actor;
import pinkvalley.core.Level;
import pinkvalley.core.Line;
import pinkvalley.core.PlayerInfo;
import pinkvalley.core.Portal;
import pinkvalley.core.Sector;
import pinkvalley.core.Vec2;
import pinkvalley.loader.GameData;

/** Everything needed to draw a running level. The client asks for a camera, then for what that camera sees. */
public final class Scene {
	/** Neighbouring triangles of the sorted mesh with the same skin. */
	public record Run(Skin skin, int first, int count) {}

	/** Shows the picture of another camera inside a polygon. "flip": left and right are swapped, because a mirror shows it. */
	public record Window(View view, Mesh hole, boolean flip) {}

	/** What one camera sees, on top of the meshes of the World. */
	public static final class Shot {
		public View view;
		public final Map<Skin, Mesh> solid = new HashMap<>();
		public final Mesh sorted = new Mesh();
		public final List<Run> runs = new ArrayList<>();
		public final List<Window> windows = new ArrayList<>();
	}

	/** Mirrors inside mirrors, like r_mirror_recursions. */
	private static final int DEPTH = 4;

	public final Level level;
	public final World world;
	public final Things things;
	private final PlayerInfo player;
	private double[] old, now;
	private double time;

	public Scene(Level level, PlayerInfo player, Looks looks, Rotations rotations, GameData data) {
		this.level = level;
		this.player = player;
		world = new World(level, looks);
		things = new Things(level, looks, rotations, data);
		old = now = eye();
	}

	private Actor camera() { return player.camera != null && !player.camera.bDestroyed ? player.camera : player.mo; }

	private double[] eye() {
		Actor c = camera();
		return new double[] {c.pos.x(), c.pos.y(), c.player != null ? c.player.viewz : c.pos.z() + c.cameraHeight, c.angle, c.pitch, c.roll};
	}

	/** Call after every tic of the level. */
	public void tick() {
		world.tick();
		Actor before = camera();
		old = now;
		now = eye();
		if (before.teleported) {
			old = now;
			before.teleported = false;
		}
	}

	/** Starts a picture at "t" between the last two tics. Call "finish" when it is done. */
	public void begin(double t) {
		time = t;
		world.place(t);
		world.frame();
	}

	public void finish() { world.place(1); }

	/** The player's view. The angles are mouse movement the simulation has not used yet. */
	public View view(double turn, double tilt) {
		Actor c = camera();
		double[] e = new double[6];
		for (int i = 0; i < 3; i++) e[i] = old[i] + (now[i] - old[i]) * time;
		for (int i = 3; i < 6; i++) e[i] = old[i] + Math.IEEEremainder(now[i] - old[i], 360) * time;
		if (c.player == player) {
			// The own view turns at once, as in GZDoom.
			e[3] = now[3] + turn;
			e[4] = Math.clamp(now[4] + tilt, player.minPitch, Math.max(player.minPitch, player.maxPitch));
		}
		Sector s = level.sectorAt(e[0], e[1]);
		e[2] = Math.max(Math.min(e[2], s.ceilingplane.z(e[0], e[1]) - 4), s.floorplane.z(e[0], e[1]) + 4);
		return new View(e[0], e[1], e[2], e[3], e[4], e[5], player.fOV > 0 ? player.fOV : 90, null, c, player.extralight * 8, 0);
	}

	public Shot shot(View v) {
		Shot s = new Shot();
		s.view = v;
		List<Face> clear = new ArrayList<>(world.clear);
		things.actors(v, time, f -> {
			if (f.skin.style().sorted()) clear.add(f);
			else f.into(s.solid.computeIfAbsent(f.skin, k -> new Mesh()));
		}, s.solid);
		things.marks(world, world::moves, f -> f.into(s.solid.computeIfAbsent(f.skin, k -> new Mesh())));
		sort(v, clear, s);
		if (v.depth() < DEPTH) windows(v, s);
		return s;
	}

	/** From far to near. */
	private static void sort(View v, List<Face> clear, Shot s) {
		record Far(Face face, double depth) {}
		double cos = Math.cos(Math.toRadians(v.yaw())), sin = Math.sin(Math.toRadians(v.yaw()));
		List<Far> l = new ArrayList<>(clear.size());
		for (Face f : clear) {
			double x = 0, y = 0;
			for (int i = 0; i < f.n; i++) {
				x += f.c[i * Face.STEP];
				y += f.c[i * Face.STEP + 1];
			}
			l.add(new Far(f, (x / f.n - v.x()) * cos + (y / f.n - v.y()) * sin));
		}
		// shortcut: sorted by the middle of each face, sort by planes like GZDoom if a large window ever covers a sprite in front of it.
		l.sort((a, b) -> Double.compare(b.depth, a.depth));
		for (Far f : l) {
			int first = s.sorted.size;
			f.face.into(s.sorted);
			Run last = s.runs.isEmpty() ? null : s.runs.getLast();
			if (last != null && last.skin.equals(f.face.skin)) s.runs.set(s.runs.size() - 1, new Run(last.skin, last.first, last.count + s.sorted.size - first));
			else s.runs.add(new Run(f.face.skin, first, s.sorted.size - first));
		}
	}

	private void windows(View v, Shot s) {
		record Way(double x, double y, double z, double turn) {}
		Map<Object, Window> all = new HashMap<>();
		for (Walls.Gate g : world.gates) {
			Line l = g.line();
			if (l.sideOf(v.x(), v.y()) == 1 || !inSight(v, g.face()) || v.clip() != null && behind(v.clip(), g.face())) continue;
			Window w;
			if (g.mirror()) w = all.computeIfAbsent(l, k -> {
				double len = l.dx * l.dx + l.dy * l.dy, r = ((v.x() - l.v1.x) * l.dx + (v.y() - l.v1.y) * l.dy) / len;
				// A proper camera at the mirrored place; the client swaps left and right of its picture.
				View m = v.at(2 * (l.v1.x + r * l.dx) - v.x(), 2 * (l.v1.y + r * l.dy) - v.y(), v.z(), 2 * l.angle() - v.yaw(), l);
				return new Window(new View(m.x(), m.y(), m.z(), m.yaw(), m.pitch(), -m.roll(), m.fov(), l, null, m.extraLight(), m.depth()), new Mesh(), true);
			});
			else {
				Vec2 p = Portal.move(l, new Vec2(v.x(), v.y())), zero = Portal.move(l, Vec2.ZERO);
				double turn = Portal.turn(l), rise = Portal.rise(l);
				// Neighbouring lines that lead to the same place share one picture.
				Way way = new Way(Math.rint(zero.x() * 8), Math.rint(zero.y() * 8), Math.rint(rise * 8), Math.rint(Math.IEEEremainder(turn, 360) * 8));
				w = all.computeIfAbsent(way, k -> new Window(v.at(p.x(), p.y(), v.z() + rise, v.yaw() + turn, l.portalTarget), new Mesh(), false));
			}
			g.face().into(w.hole());
		}
		s.windows.addAll(all.values());
	}

	private static boolean behind(Line clip, Face f) {
		for (int i = 0; i < f.n; i++) if (clip.sideOf(f.c[i * Face.STEP], f.c[i * Face.STEP + 1]) == 0) return false;
		return true;
	}

	/** Some corner lies in front of the camera, roughly within its field of view. */
	private static boolean inSight(View v, Face f) {
		double cos = Math.cos(Math.toRadians(v.yaw())), sin = Math.sin(Math.toRadians(v.yaw())), wide = Math.max(1, Math.tan(Math.toRadians(v.fov() / 2)) * 2.2) / Math.max(0.2, Math.cos(Math.toRadians(v.pitch())));
		boolean front = false, left = false, right = false;
		for (int i = 0; i < f.n; i++) {
			double dx = f.c[i * Face.STEP] - v.x(), dy = f.c[i * Face.STEP + 1] - v.y(), d = dx * cos + dy * sin, s = dx * sin - dy * cos;
			front |= d > 0;
			left |= s > -wide * d;
			right |= s < wide * d;
		}
		return front && left && right || Math.abs(v.pitch()) > 60;
	}
}
