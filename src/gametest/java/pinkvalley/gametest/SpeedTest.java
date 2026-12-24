package pinkvalley.gametest;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.TitleScreen;
import pinkvalley.client.Game;
import pinkvalley.client.PlayScreen;
import pinkvalley.core.Globals;

/** Measures frames and tics at 2560 x 1440 while the player turns around. On Vulkan only with PV_SIZE=2560x1440. */
public final class SpeedTest implements FabricClientGameTest {
	private static final int FRAMES = 360;

	@Override public void runTest(ClientGameTestContext c) {
		PlayScreen.byHand = true;
		String backend = c.computeOnClient(mc -> com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo().backendName());
		if (c.computeOnClient(mc -> mc.getWindow().getWidth()) != 2560) {
			if (!backend.equals("OpenGL")) return;
			c.getInput().resizeWindow(2560, 1440);
		}
		c.runOnClient(mc -> {
			mc.options.enableVsync().set(false);
			mc.options.framerateLimit().set(260);
		});
		c.waitForScreen(TitleScreen.class);
		c.clickScreenButton("pinkvalley.title");
		c.waitFor(mc -> mc.gui.screen() instanceof PlayScreen s && s.game() != null, 1200);
		for (String map : new String[] {"a_new_day", "monono"}) {
			double[] ms = c.computeOnClient(mc -> {
				Game g = ((PlayScreen) mc.gui.screen()).game();
				g.open(map);
				// Out on the street, where most is in view.
				if (map.equals("a_new_day")) Globals.players[0].mo.SetOrigin(new pinkvalley.core.Vec3(-5985, 6026, 0), false);
				double tic = 0, frame = 0;
				for (int i = -200; i < FRAMES; i++) {
					long start = System.nanoTime();
					g.face(i, 0);
					g.tick(0, 0, 0);
					long half = System.nanoTime();
					mc.renderFrame(false);
					if (i < 0) continue;
					tic += half - start;
					frame += System.nanoTime() - half;
				}
				return new double[] {tic / FRAMES / 1e6, frame / FRAMES / 1e6};
			});
			System.out.printf("speed test: %s, %s: %.2f ms per frame, %.2f ms per tic%n", backend, map, ms[1], ms[0]);
			// Even a frame with a tic in it has to be in time.
			if (ms[0] + ms[1] > 1000 / 144.0) throw new AssertionError("Less than 144 frames per second in " + map);
		}
		c.setScreen(TitleScreen::new);
	}
}
