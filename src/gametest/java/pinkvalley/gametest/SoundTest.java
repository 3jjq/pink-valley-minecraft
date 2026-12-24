package pinkvalley.gametest;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.TitleScreen;
import pinkvalley.client.Game;
import pinkvalley.client.PlayScreen;
import pinkvalley.core.Actor;
import pinkvalley.core.Globals;
import pinkvalley.core.Vec3;

/** Listens to the finished mix without a loudspeaker. */
public final class SoundTest implements FabricClientGameTest {
	/** Loudness of the left and the right side. */
	private static double[] loudness(Game g, double seconds) {
		float[] mix = g.listen((int) (seconds * 44100));
		double l = 0, r = 0;
		for (int i = 0; i < mix.length; i += 2) { l += mix[i] * mix[i]; r += mix[i + 1] * mix[i + 1]; }
		return new double[] {Math.sqrt(2 * l / mix.length), Math.sqrt(2 * r / mix.length)};
	}

	private static void check(boolean ok, String what, double[] v) {
		System.out.printf("sound test: %s: left %.5f, right %.5f%n", what, v[0], v[1]);
		if (!ok) throw new AssertionError(what + " (left " + v[0] + ", right " + v[1] + ")");
	}

	@Override public void runTest(ClientGameTestContext c) {
		PlayScreen.byHand = true;
		c.waitForScreen(TitleScreen.class);
		c.clickScreenButton("pinkvalley.title");
		c.waitFor(mc -> mc.gui.screen() instanceof PlayScreen s && s.game() != null, 1200);
		c.runOnClient(mc -> {
			PlayScreen s = (PlayScreen) mc.gui.screen();
			Game g = s.game();
			g.open("a_new_day");
			for (int i = 0; i < 10; i++) s.step();
			g.hear(1, 1, false, false);
			double[] v = loudness(g, 5);
			// Half as loud as in the file, which is GZDoom's proportion of music to sounds.
			check(g.speaker().song().equals("d_dm2int") && Math.abs(v[0] - 0.0083 * 0.5 * Math.sqrt(0.5)) < 0.0005, "the song of the level plays", v);
			g.hear(1, 0, false, false);
			// OpenAL turns the volume down without a click, so the first moment still sounds.
			loudness(g, 0.5);
			v = loudness(g, 1);
			check(v[0] + v[1] < 1e-4, "without music it is silent", v);

			Actor me = Globals.players[0].mo, o = g.level().actors().stream().filter(a -> a != me).findFirst().orElseThrow();
			o.pos = me.pos.plus(Actor.RotateVector(new pinkvalley.core.Vec2(0, 100), me.angle).x(), Actor.RotateVector(new pinkvalley.core.Vec2(0, 100), me.angle).y(), 0);
			g.speaker().play(o, "weapons/shotgf", 1, 0, 1, 1, 0, 0);
			g.hear(1, 0, false, false);
			v = loudness(g, 0.5);
			check(v[0] > 2 * v[1] && v[0] > 0.01, "a sound on the left", v);
			double near = v[0];
			o.pos = me.pos.plus(new Vec3(1000, 0, 0));
			g.speaker().play(o, "weapons/shotgf", 1, 0, 1, 1, 0, 0);
			g.hear(1, 0, false, false);
			v = loudness(g, 0.5);
			check(v[0] + v[1] > 0 && v[0] + v[1] < near / 4, "the same from far away", v);
			loudness(g, 10);
			g.hear(1, 0, false, false);
			if (g.speaker().playing(o, 1, "")) throw new AssertionError("the sound never ends");

			// Every sound of the mod can be played, the Ogg files too.
			for (String l : new String[] {"CLICKMP3", "DSINGLE1", "FIREREVM"}) {
				g.speaker().play(null, l, 0, 0, 1, 0, 0, 0);
				g.hear(1, 0, false, false);
				v = loudness(g, 1);
				check(v[0] > 1e-4, "the Ogg file " + l, v);
				loudness(g, 5);
			}
		});
		c.setScreen(TitleScreen::new);
	}
}
