package pinkvalley.gametest;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import pinkvalley.client.Game;
import pinkvalley.client.PlayScreen;
import pinkvalley.core.Globals;
import pinkvalley.core.Story;
import pinkvalley.core.Walker;

/** Plays the story from the first morning on and takes a picture of every moment in docs/STORY_CHECK.md. */
public final class StoryRunTest implements FabricClientGameTest {
	private static Game game(Minecraft mc) { return ((PlayScreen) mc.gui.screen()).game(); }

	private final java.util.concurrent.atomic.AtomicInteger shots = new java.util.concurrent.atomic.AtomicInteger();

	private void shot(ClientGameTestContext c, String what) {
		c.waitTick();
		c.takeScreenshot(String.format("story-%02d-%s", shots.getAndIncrement(), what.replace(' ', '-')));
	}

	private static void map(ClientGameTestContext c, String name) {
		String now = c.computeOnClient(mc -> game(mc).level().mapname);
		if (!now.equalsIgnoreCase(name)) throw new AssertionError("The level should be " + name + ", but it is " + now);
	}

	@Override public void runTest(ClientGameTestContext c) {
		PlayScreen.byHand = true;
		c.waitForScreen(TitleScreen.class);
		c.clickScreenButton("pinkvalley.title");
		c.waitFor(mc -> mc.gui.screen() instanceof PlayScreen s && s.game() != null, 1200);
		c.runOnClient(mc -> game(mc).open("a_new_day"));
		Walker w = new Walker((forward, side, buttons) -> c.runOnClient(mc -> game(mc).tick(forward, side, buttons)));
		Story.firstDay(w, what -> shot(c, what));
		// One tic later the next level is there and the old picture melts away.
		shot(c, "before the melt");
		w.tic(0, 0);
		map(c, "monono");
		for (int i = 0; i < 3; i++) {
			c.runOnClient(mc -> game(mc).melt(0.25));
			shot(c, "melt " + i);
		}
		c.runOnClient(mc -> { while (game(mc).melt != null) game(mc).melt(0.1); });
		Story.monono(w, what -> shot(c, what));
		// The next level isn't built yet, so the game says so instead of going on.
		if (!Globals.level.leaveTo.equalsIgnoreCase("my_name")) throw new AssertionError("The way leads to " + Globals.level.leaveTo);
		w.tic(0, 0);
		c.waitTick();
		shot(c, "the end of what is built");
		var errors = c.computeOnClient(mc -> mc.gui.screen() instanceof PlayScreen ? game(mc).errors() : java.util.Map.of());
		if (!errors.isEmpty()) throw new AssertionError("Errors in the levels: " + errors);
		c.setScreen(TitleScreen::new);
	}
}
