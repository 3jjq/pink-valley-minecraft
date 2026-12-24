package pinkvalley.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import pinkvalley.Original;
import pinkvalley.loader.MapInfo;
import pinkvalley.loader.MapLoader;
import pinkvalley.script.Scripts;

@Execution(ExecutionMode.SAME_THREAD)
class MoveTest {
	static Actor player(String map) {
		if (Scripts.current == null) Scripts.load(Original.data());
		MapInfo mi = new MapInfo(Original.data().path("zmapinfo"));
		Level l = Globals.level = new Level(new MapLoader().load(Original.data(), map), mi.maps.get(map), mi.skills.getFirst());
		MapThing s = null;
		for (MapThing t : l.map.things) if (t.type == 1) s = t;
		Actor a = Actor.create(l, Scripts.current.get("tilin"), s.x, s.y, Level.ON_FLOOR, false);
		a.angle = s.angle;
		return a;
	}

	/** Runs in every direction and never ends up inside a wall. */
	@Test
	void walkingStaysInsideTheMap() {
		for (String map : new String[] {"a_new_day", "monono", "pp"}) {
			double fastest = 0, far = 0;
			for (int dir = 0; dir < 360; dir += 15) {
				Actor a = player(map);
				Vec3 start = a.pos;
				for (int i = 0; i < 35 * 6; i++) {
					// Turning slowly makes it scrape along walls at all angles.
					a.Thrust(50 / 32.0, dir + i / 3.0);
					Physics.moveXY(a, Vec2.ZERO);
					a.SetZ(a.floorZ);
					fastest = Math.max(fastest, a.vel.xy().length() / Move.FRICTION);
					for (Line l : a.level.blockmap.lines(a.pos.x(), a.pos.y(), a.radius - 0.01))
						assertTrue(!l.cuts(a.pos.x(), a.pos.y(), a.radius - 0.01) || l.back != null && !Move.blocks(l, a), map + ": in wall " + l.index + " at " + a.pos);
					assertTrue(a.top() <= a.ceilingZ, map + ": head in the ceiling at " + a.pos);
				}
				far = Math.max(far, a.pos.minus(start).length());
			}
			System.out.println(map + ": top speed " + fastest + ", furthest " + far);
		}
	}

	/** The player's real controls, against the numbers of Doom: top speed is what is left of thrust / (1 - friction). */
	@Test
	void controlsMoveLikeDoom() {
		player("pp");
		MapInfo mi = new MapInfo(Original.data().path("zmapinfo"));
		assertEquals(16.67, speed(mi, 0x3200, 0), 0.05, "running");
		assertEquals(8.33, speed(mi, 0x1900, 0), 0.05, "walking");
		assertEquals(13.33, speed(mi, 0, 0x2800), 0.05, "running sideways");
		assertEquals(8, speed(mi, 0, 0x1800), 0.05, "walking sideways");
		assertEquals(21.34, speed(mi, 0x3200, 0x2800), 0.05, "running diagonally is faster");

		PlayerInfo p = begin(mi);
		assertEquals(41, p.viewz - p.mo.pos.z(), 0.01, "eye height");
		double floor = p.mo.pos.z(), top = 0;
		int air = 0;
		for (int i = 0; i < 40; i++) {
			p.cmd.buttons = i == 0 ? 4 : 0;
			Globals.level.tick();
			top = Math.max(top, p.mo.pos.z() - floor);
			if (p.mo.pos.z() > floor) air++;
		}
		System.out.println("jump: " + top + " high, " + air + " tics");
		assertEquals(36, top, 0.01, "jump height");
		assertEquals(16, air, 1, "tics in the air");
	}

	private static PlayerInfo begin(MapInfo mi) {
		Globals.players[0] = null;
		Level l = Globals.level = new Level(new MapLoader().load(Original.data(), "pp"), mi.maps.get("pp"), mi.skills.getFirst());
		Events.start(mi);
		l.start(mi);
		for (int i = 0; i < 35; i++) l.tick();
		return Globals.players[0];
	}

	private static double speed(MapInfo mi, int forward, int side) {
		double best = 0;
		for (int angle = 0; angle < 360; angle += 30) {
			PlayerInfo p = begin(mi);
			p.mo.angle = angle;
			double floor = p.mo.floorZ;
			for (int i = 0; i < 90; i++) {
				p.cmd.forwardmove = forward;
				p.cmd.sidemove = side;
				Vec3 at = p.mo.pos;
				Globals.level.tick();
				double now = p.mo.pos.minus(at).xy().length();
				// Off a step there is a tic without friction, which makes Doom's player faster too.
				if (p.mo.floorZ != floor) break;
				best = Math.max(best, now);
			}
		}
		return best;
	}
}
