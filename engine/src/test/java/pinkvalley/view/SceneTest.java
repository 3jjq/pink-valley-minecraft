package pinkvalley.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import pinkvalley.Original;
import pinkvalley.core.Globals;
import pinkvalley.core.Level;
import pinkvalley.loader.Defs;
import pinkvalley.loader.GameData;
import pinkvalley.loader.MapInfo;
import pinkvalley.script.Scripts;

/** Builds the triangles of every map while it runs. */
@Execution(ExecutionMode.SAME_THREAD)
class SceneTest {
	private static MapInfo mi;
	private static Looks looks;
	private static Rotations rotations;

	@BeforeAll static void load() {
		GameData data = Original.data();
		Scripts.load(data);
		mi = new MapInfo(data.path("zmapinfo"));
		looks = new Looks(Original.textures(), new Defs(data, Original.textures()));
		rotations = new Rotations(Original.textures());
	}

	static List<String> maps() { return Original.MAPS; }

	static Scene start(String map) {
		Globals.players[0] = null;
		Level l = Level.open(Original.data(), mi, map, mi.skills.getFirst(), null);
		return new Scene(l, Globals.players[0], looks, rotations, Original.data());
	}

	private static void check(String what, Map<Skin, Mesh> all) {
		all.forEach((s, m) -> {
			assertEquals(0, m.size % 3, what);
			for (int i = 0; i < m.size * Mesh.INTS; i++) {
				int k = i % Mesh.INTS;
				if (k < 5 || k == 7 || k == 8 || k > 10) assertTrue(Float.isFinite(Float.intBitsToFloat(m.data[i])), what + " " + s + " value " + k);
			}
		});
	}

	@ParameterizedTest @MethodSource("maps")
	void builds(String map) {
		Scene s = start(map);
		long slowest = 0, sum = 0;
		int shots = 0;
		for (int t = 0; t < 70; t++) {
			s.level.tick();
			s.tick();
			long a = System.nanoTime();
			s.begin(0.5);
			Scene.Shot shot = s.shot(s.view(t * 5, 0));
			s.finish();
			long d = System.nanoTime() - a;
			if (t > 35) {
				sum += d;
				shots++;
				slowest = Math.max(slowest, d);
			}
			if (t == 69) {
				check(map, s.world.fixed);
				check(map, s.world.moving);
				check(map, shot.solid);
				assertEquals(shot.sorted.size, shot.runs.stream().mapToInt(Scene.Run::count).sum());
				System.out.printf("%s: %d fixed corners in %d skins, %d pieces move, %d see-through runs, %d windows, %.1f ms per picture, slowest %.1f%n", map, s.world.fixed.values().stream().mapToInt(m -> m.size).sum(),
					s.world.fixed.size(), s.world.movingPieces(), shot.runs.size(), shot.windows.size(), sum / 1e6 / shots, slowest / 1e6);
			}
		}
	}

	/** After a picture every room must be back where the simulation left it. */
	@Test void putsEverythingBack() {
		Scene s = start("my_name");
		for (int t = 0; t < 200; t++) {
			s.level.tick();
			s.tick();
			double before = 0, after = 0;
			for (var c : s.level.map.sectors) before += c.floorplane.d + c.ceilingplane.d;
			s.begin(0.3);
			s.finish();
			for (var c : s.level.map.sectors) after += c.floorplane.d + c.ceilingplane.d;
			assertEquals(before, after);
		}
	}
}
