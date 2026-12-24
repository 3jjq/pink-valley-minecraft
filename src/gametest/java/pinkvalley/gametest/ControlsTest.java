package pinkvalley.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.TitleScreen;
import pinkvalley.client.PlayScreen;
import pinkvalley.core.Actor;
import pinkvalley.core.Globals;

/** In real time with keyboard and mouse, as a person plays. */
public final class ControlsTest implements FabricClientGameTest {
	private static Actor me(ClientGameTestContext c) { return c.computeOnClient(mc -> Globals.players[0].mo); }
	private static int tics(ClientGameTestContext c) { return c.computeOnClient(mc -> Globals.level.maptime); }
	private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

	@Override public void runTest(ClientGameTestContext c) {
		PlayScreen.byHand = false;
		try {
			c.waitForScreen(TitleScreen.class);
			c.clickScreenButton("pinkvalley.title");
			c.waitFor(mc -> mc.gui.screen() instanceof PlayScreen s && s.game() != null, 1200);
			// Out on the street there is room to walk.
			c.runOnClient(mc -> me(mc).SetOrigin(new pinkvalley.core.Vec3(-5985, 6026, 0), false));
			c.waitTicks(10);

			int t = tics(c);
			long start = System.nanoTime();
			c.waitTicks(60);
			double perSecond = (tics(c) - t) / ((System.nanoTime() - start) / 1e9);
			System.out.printf("controls test: %.1f tics per second%n", perSecond);
			check(perSecond > 33 && perSecond < 37, "The game runs at " + perSecond + " tics per second instead of 35");

			double angle = me(c).angle, pitch = me(c).pitch;
			c.getInput().moveCursor(100, 40);
			c.waitTicks(4);
			System.out.printf("controls test: the mouse turned %.2f and %.2f degrees%n", me(c).angle - angle, me(c).pitch - pitch);
			check(me(c).angle < angle - 1 && me(c).pitch > pitch + 1, "Mouse to the right and down must turn the view there");

			var from = me(c).pos;
			c.getInput().holdKeyFor(o -> o.keyUp, 20);
			c.waitTicks(10);
			double way = me(c).pos.minus(from).length();
			System.out.printf("controls test: walked %.1f%n", way);
			check(way > 5, "Forward doesn't walk");
			from = me(c).pos;
			c.waitTicks(10);
			check(me(c).pos.minus(from).length() < 1, "Still walking although no key is held");

			c.getInput().pressKey(InputConstants.KEY_ESCAPE);
			c.waitTicks(2);
			t = tics(c);
			c.takeScreenshot("controls-paused");
			c.waitTicks(10);
			check(tics(c) == t, "The game goes on while it is paused");
			c.clickScreenButton("menu.returnToGame");
			c.waitTicks(10);
			check(tics(c) > t, "The game doesn't go on after the pause");
			c.takeScreenshot("controls-playing");
			c.getInput().pressKey(InputConstants.KEY_ESCAPE);
			c.waitTicks(2);
			c.clickScreenButton("pinkvalley.leave");
			c.waitForScreen(TitleScreen.class);
		} finally {
			PlayScreen.byHand = true;
		}
	}

	private static Actor me(net.minecraft.client.Minecraft mc) { return Globals.players[0].mo; }
}
