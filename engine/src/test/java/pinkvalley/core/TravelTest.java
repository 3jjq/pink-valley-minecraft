package pinkvalley.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import pinkvalley.Original;
import pinkvalley.loader.MapInfo;
import pinkvalley.script.Scripts;

/** Leaving one level and arriving in the next with the same player. */
class TravelTest {
	@Test void takesThePlayerAlong() {
		Scripts.load(Original.data());
		MapInfo mi = new MapInfo(Original.data().path("zmapinfo"));
		Globals.players[0] = null;
		Level l = Level.open(Original.data(), mi, "a_new_day", mi.skills.getFirst(), null);
		for (int i = 0; i < 100; i++) l.tick();
		Actor a = Globals.players[0].mo;
		assertTrue(a.GiveInventory(Scripts.current.get("shell"), 7, false));
		l.exit(false, 0);
		assertEquals("monono", l.leaveTo);
		Level m = l.next(Original.data(), mi);
		PlayerInfo p = Globals.players[0];
		assertSame(a, p.mo);
		assertSame(m, a.level);
		assertSame(m, a.inv.level);
		assertNotNull(m.start);
		assertEquals(m.start.x, a.pos.x());
		for (int i = 0; i < 100; i++) m.tick();
		assertEquals(0.3, a.speed, 0.001, "the enter script of the new level ran");
		int shells = 0;
		for (Actor i = a.inv; i != null; i = i.inv) if (i.zclass.name.equals("shell")) shells++;
		assertEquals(1, shells);
		double x = a.pos.x(), y = a.pos.y();
		// The start looks at a wall.
		a.angle = 0;
		for (int i = 0; i < 70; i++) {
			p.cmd.forwardmove = 0x3200;
			m.tick();
		}
		assertTrue(Math.hypot(a.pos.x() - x, a.pos.y() - y) > 30, "walks");
	}
}
