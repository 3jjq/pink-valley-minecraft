package pinkvalley.gametest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import pinkvalley.client.PlayScreen;
import pinkvalley.core.Level;
import pinkvalley.core.Sector;
import pinkvalley.view.View;

/** Takes pictures of the levels from fixed points. tools/compare takes the same ones in GZDoom. */
public final class PictureTest implements FabricClientGameTest {
	private static final String[] MAPS = java.util.Optional.ofNullable(System.getenv("PV_MAPS")).orElse("a_new_day,monono").split(",");
	private static final int POINTS = 14;

	private static PlayScreen screen(Minecraft mc) { return (PlayScreen) mc.gui.screen(); }

	private static void tics(ClientGameTestContext c, int n) {
		c.runOnClient(mc -> { for (int i = 0; i < n; i++) screen(mc).step(); });
		c.waitTick();
	}

	/** Eye height above rooms that lie far from each other, each looking along its longest free line. */
	private static List<double[]> points(Level l) {
		List<double[]> all = new ArrayList<>(), chosen = new ArrayList<>();
		for (Sector s : l.map.sectors) {
			double x = Math.rint(s.centerspot.x()), y = Math.rint(s.centerspot.y());
			if (l.map.sectorAt(x, y) != s || s.ceilingplane.z(x, y) - s.floorplane.z(x, y) < 60) continue;
			double best = 0, angle = 0;
			for (int a = 0; a < 360; a += 15) {
				double d = 0, r = Math.toRadians(a);
				while (d < 3000) {
					Sector o = l.map.sectorAt(x + d * Math.cos(r), y + d * Math.sin(r));
					if (o.floorplane.z(x, y) > s.floorplane.z(x, y) + 40 || o.ceilingplane.z(x, y) < s.floorplane.z(x, y) + 42) break;
					d += 16;
				}
				if (d > best) { best = d; angle = a; }
			}
			if (best > 100) all.add(new double[] {x, y, s.floorplane.z(x, y) + 41, angle, 0});
		}
		chosen.add(new double[] {l.start.x, l.start.y, l.sectorAt(l.start.x, l.start.y).floorplane.z(l.start.x, l.start.y) + 41, (l.start.angle + 135) % 360, 0});
		while (chosen.size() < POINTS && !all.isEmpty()) {
			double[] next = all.stream().max(Comparator.comparingDouble(p -> chosen.stream().mapToDouble(q -> Math.hypot(p[0] - q[0], p[1] - q[1])).min().orElseThrow())).orElseThrow();
			all.remove(next);
			// Looking up and down shows the stretched pixels.
			next[4] = chosen.size() % 4 == 0 ? 25 : chosen.size() % 4 == 2 ? -15 : 0;
			chosen.add(next);
		}
		return chosen;
	}

	@Override public void runTest(ClientGameTestContext c) {
		PlayScreen.byHand = true;
		Path out = FabricLoader.getInstance().getGameDir().resolve("../../../reference").normalize();
		c.getInput().resizeWindow(854, 480);
		c.waitForScreen(TitleScreen.class);
		c.clickScreenButton("pinkvalley.title");
		c.waitFor(mc -> mc.gui.screen() instanceof PlayScreen s && s.game() != null, 1200);
		try {
			Files.createDirectories(out);
			for (String map : MAPS) {
				c.runOnClient(mc -> screen(mc).game().open(map));
				tics(c, 45);
				List<double[]> points = c.computeOnClient(mc -> points(screen(mc).game().level()));
				Path log = out.resolve(map + ".log");
				List<Integer> times = !Files.exists(log) ? List.of() : Files.readAllLines(log, java.nio.charset.StandardCharsets.ISO_8859_1).stream().filter(l -> l.startsWith("pvtime ")).map(l -> Integer.parseInt(l.substring(7).strip())).toList();
				StringBuilder list = new StringBuilder();
				for (int i = 0; i < points.size(); i++) {
					double[] p = points.get(i);
					list.append(String.format(Locale.ROOT, "%.1f:%.1f:%.1f:%.1f:%.1f%n", p[0], p[1], p[2], p[3], p[4]));
					c.runOnClient(mc -> screen(mc).game().camera = new View(p[0], p[1], p[2], p[3], p[4], 0, 90, null, null, 0, 0));
					// The moment the reference picture shows, once there is one.
					int wait = i < times.size() ? times.get(i) + 4 - c.computeOnClient(mc -> screen(mc).game().level().maptime) : 5;
					tics(c, Math.max(0, wait));
					Path shot = c.takeScreenshot(map + "-" + i);
					Files.move(shot, out.resolve(String.format("%s-%02d-port.png", map, i)), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
				}
				Files.writeString(out.resolve(map + ".txt"), list);
			}
		} catch (IOException e) {
			throw new AssertionError(e);
		}
		var errors = c.computeOnClient(mc -> screen(mc).game().errors());
		if (!errors.isEmpty()) throw new AssertionError("Errors in the levels: " + errors);
		c.setScreen(TitleScreen::new);
	}
}
