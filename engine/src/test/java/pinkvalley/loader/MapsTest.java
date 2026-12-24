package pinkvalley.loader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import pinkvalley.Original;
import pinkvalley.core.Bsp;
import pinkvalley.core.LevelMap;
import pinkvalley.core.Line;
import pinkvalley.core.Sector;
import pinkvalley.core.Side;

class MapsTest {
	@Test
	void everyMapLoads() {
		GameData data = Original.data();
		Textures tex = Original.textures();
		List<String> problems = Collections.synchronizedList(new ArrayList<>());
		Original.MAPS.parallelStream().forEach(name -> {
			long t = System.nanoTime();
			MapLoader loader = new MapLoader();
			LevelMap m = loader.load(data, name);
			loader.unknown.stream().distinct().forEach(u -> problems.add(name + ": unknown property " + u));
			TreeMap<String, Integer> missing = new TreeMap<>();
			for (Side s : m.sides) if (s.sector != null) for (int i = 0; i < 3; i++) if (!s.texture[i].equals("-") && tex.find(s.texture[i], Texture.Use.WALL) == null) missing.merge(s.texture[i], 1, Integer::sum);
			for (Sector s : m.sectors) for (Sector.Surface f : s.surface) if (tex.find(f.texture, Texture.Use.FLAT) == null) missing.merge("flat " + f.texture, 1, Integer::sum);
			if (!missing.isEmpty()) problems.add(name + ": missing textures " + missing);
			// Every line must separate exactly the sectors its sides name. Outside the map the nearest room answers, as in GZDoom.
			int wrong = 0, checked = 0;
			StringBuilder where = new StringBuilder();
			for (Line l : m.lines) {
				double len = Math.hypot(l.dx, l.dy);
				if (len < 1) continue;
				double nx = l.dy / len * 0.05, ny = -l.dx / len * 0.05, mx = l.v1.x + l.dx * 0.51, my = l.v1.y + l.dy * 0.51;
				checked++;
				if ((m.bsp.leafOfThing(mx + nx, my + ny).sector != l.frontSector() || l.back != null && m.bsp.leafOfThing(mx - nx, my - ny).sector != l.backSector()) && wrong++ < 8) where.append(" ").append(l.index).append(" at ").append(mx).append(" ").append(my);
			}
			double area = 0;
			for (Bsp.Leaf f : m.bsp.leaves) if (f.sector != null) area += area(f.outline);
			double real = 0;
			for (Line l : m.lines) {
				double c = (l.v1.x * l.v2.y - l.v2.x * l.v1.y) / 2;
				if (l.back == null) real -= c;
			}
			System.out.printf("%-24s lines %5d sectors %4d things %4d leaves %5d wrong sides %d/%d area %.0f vs %.0f, %d ms%n", name, m.lines.length, m.sectors.length, m.things.length, m.bsp.leaves.size(), wrong, checked, area, real, (System.nanoTime() - t) / 1000000);
			// The original maps contain overlapping lines that contradict each other (docs/BUGS.md, B-1), so a few can't match.
			if (wrong > checked / 65) problems.add(name + ": " + wrong + " lines have the wrong sector next to them:" + where);
		});
		assertEquals("", String.join("\n", problems));
	}

	private static double area(double[] o) {
		double a = 0;
		for (int i = 0; i < o.length; i += 2) {
			int j = (i + 2) % o.length;
			a += o[i] * o[j + 1] - o[j] * o[i + 1];
		}
		return Math.abs(a) / 2;
	}

	@Test
	void everyPictureDecodes() {
		List<String> bad = Collections.synchronizedList(new ArrayList<>());
		Original.textures().all.parallelStream().forEach(t -> {
			try {
				t.image();
			} catch (RuntimeException e) {
				bad.add(t + ": " + e);
			}
		});
		System.out.println(Original.textures().all.size() + " textures");
		assertEquals(List.of(), bad.stream().sorted().toList());
		assertTrue(new TreeSet<>(Original.textures().names(Texture.Use.SPRITE)).size() > 6000);
	}
}
