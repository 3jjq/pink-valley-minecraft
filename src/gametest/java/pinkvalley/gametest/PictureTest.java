package pinkvalley.gametest;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import pinkvalley.client.PlayScreen;

/** Plays the first levels tic by tic and takes pictures. */
public final class PictureTest implements FabricClientGameTest {
	private static PlayScreen screen(Minecraft mc) { return (PlayScreen) mc.gui.screen(); }

	private static void tics(ClientGameTestContext c, int n) {
		c.runOnClient(mc -> { for (int i = 0; i < n; i++) screen(mc).step(); });
		c.waitTick();
	}

	@Override public void runTest(ClientGameTestContext c) {
		PlayScreen.byHand = true;
		c.waitForScreen(TitleScreen.class);
		c.clickScreenButton("pinkvalley.title");
		c.waitFor(mc -> mc.gui.screen() instanceof PlayScreen s && s.game() != null, 1200);
		tics(c, 40);
		c.takeScreenshot("a_new_day-start");
		for (int turn = 1; turn < 4; turn++) {
			c.runOnClient(mc -> screen(mc).game().face(screen(mc).game().yaw() + 90, 0));
			tics(c, 1);
			c.takeScreenshot("a_new_day-turn" + turn);
		}
		c.runOnClient(mc -> screen(mc).game().go("monono"));
		tics(c, 40);
		for (int turn = 0; turn < 4; turn++) {
			int yaw = 90 * turn;
			c.runOnClient(mc -> screen(mc).game().face(yaw, 0));
			tics(c, 1);
			c.takeScreenshot("monono-" + yaw);
		}
		var errors = c.computeOnClient(mc -> screen(mc).game().errors());
		if (!errors.isEmpty()) throw new AssertionError("Errors in the levels: " + errors);
		c.setScreen(TitleScreen::new);
	}
}
