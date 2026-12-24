package pinkvalley.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import pinkvalley.Original;
import pinkvalley.loader.MapInfo;
import pinkvalley.script.Scripts;

/** Where things stand. The reference comes from the real GZDoom (tools/compare/things.sh). */
@Execution(ExecutionMode.SAME_THREAD)
class ThingsTest {
	private static Level open(String map) {
		if (Scripts.current == null) Scripts.load(Original.data());
		MapInfo mi = new MapInfo(Original.data().path("zmapinfo"));
		Globals.players[0] = null;
		return Level.open(Original.data(), mi, map, mi.skills.getFirst(), null);
	}

	private static String at(String type, double x, double y) { return String.format(Locale.ROOT, "%s %.1f %.1f", type.toLowerCase(Locale.ROOT), x, y).replace("-0.0", "0.0"); }

	@Test void standWhereTheOriginalPutsThem() throws Exception {
		Path dir = Path.of("..", "reference", "things");
		Assumptions.assumeTrue(Files.isDirectory(dir), "no reference taken");
		List<String> wrong = new ArrayList<>();
		int checked = 0;
		for (Path log : Files.list(dir).filter(p -> p.toString().endsWith(".log")).sorted().toList()) {
			String map = log.getFileName().toString().replace(".log", "");
			Map<String, List<double[]>> real = new HashMap<>();
			for (String l : Files.readAllLines(log, StandardCharsets.ISO_8859_1)) if (l.startsWith("pvthing ")) {
				String[] w = l.split(" ");
				real.computeIfAbsent(at(w[1], Double.parseDouble(w[2]), Double.parseDouble(w[3])), k -> new ArrayList<>()).add(new double[] {Double.parseDouble(w[4]), Double.parseDouble(w[5]), Double.parseDouble(w[6])});
			}
			Level l = open(map);
			l.tick();
			for (Actor a : l.actors()) {
				// What flies or is chosen by chance can't be compared.
				if (!a.vel.isZero() || a.bSPAWNFLOAT || a.bNOSECTOR && a.bNOBLOCKMAP || a.owner != null) continue;
				List<double[]> r = real.get(at(a.zclass.name, a.pos.x(), a.pos.y()));
				if (r == null) continue;
				checked++;
				if (r.stream().noneMatch(v -> Math.abs(v[0] - a.pos.z()) < 0.02 && Math.abs(v[1] - a.floorZ) < 0.02 && Math.abs(v[2] - a.ceilingZ) < 0.02))
					wrong.add(map + ": " + at(a.zclass.name, a.pos.x(), a.pos.y()) + " is at " + a.pos.z() + " between " + a.floorZ + " and " + a.ceilingZ + ", should be " + java.util.Arrays.toString(r.getFirst()));
			}
		}
		System.out.println("things compared: " + checked);
		assertTrue(checked > 20000, "only " + checked + " compared");
		assertEquals("", String.join("\n", wrong));
	}

	@Test void slopesFromCorners() {
		Level l = open("super");
		for (Actor a : l.actors()) if (a.zclass.name.equals("cebolla") && a.pos.x() == -560 && a.pos.y() == -1126) {
			assertEquals(44, a.ceilingZ, 0.01, "the shelf above is made of corner heights");
			return;
		}
		throw new AssertionError("no onion on the shelf");
	}

	@Test void previousPositionIsOneTicOld() {
		Level l = open("monono");
		PlayerInfo p = Globals.players[0];
		p.mo.angle = 0;
		for (int i = 0; i < 40; i++) {
			Vec3 before = p.mo.pos;
			p.cmd.forwardmove = 0x3200;
			l.tick();
			assertEquals(before, p.mo.prev);
		}
	}
}
