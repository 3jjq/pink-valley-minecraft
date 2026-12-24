package pinkvalley.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import pinkvalley.Original;
import pinkvalley.loader.MapInfo;
import pinkvalley.loader.MapLoader;
import pinkvalley.script.Scripts;

/** Lets every level run with a player who walks, shoots and uses things. One game per process, so the maps take turns. */
@Execution(ExecutionMode.SAME_THREAD)
class PlayTest {
	static final java.util.List<String> MAPS = Original.MAPS;

	@ParameterizedTest
	@FieldSource("MAPS")
	void runs(String map) {
		if (Scripts.current == null) Scripts.load(Original.data());
		MapInfo mi = new MapInfo(Original.data().path("zmapinfo"));
		Globals.players[0] = null;
		Level l = Globals.level = new Level(new MapLoader().load(Original.data(), map), mi.maps.get(map), mi.skills.getFirst());
		Events.start(mi);
		Map<String, Integer> errors = new TreeMap<>();
		l.onError = e -> errors.merge(what(e), 1, Integer::sum);
		l.start(mi);
		PlayerInfo p = Globals.players[0];
		long t = System.nanoTime();
		for (int i = 0; i < 35 * 20; i++) {
			p = Globals.players[0];
			p.cmd.forwardmove = 0x3200;
			p.cmd.yaw = i % 70 < 20 ? 500 : 0;
			p.cmd.buttons = (i / 5 % 2 == 0 ? 1 : 0) | (i % 9 == 0 ? 2 : 0);
			l.tick();
		}
		System.out.printf("%s: %d actors, %d/%d killed, health %d, at %s, %.2f ms per tic%n", map, l.actors().size(), l.killed_monsters, l.total_monsters, p.health, p.mo.pos, (System.nanoTime() - t) / 1e6 / 700);
		l.problems.forEach(x -> System.out.println("  problem: " + x));
		errors.forEach((k, v) -> System.out.println("  " + v + "x " + k));
		assertEquals(0, errors.size() + l.problems.size());
	}

	private static String what(Throwable e) {
		StringBuilder b = new StringBuilder(e.toString());
		int n = 0;
		if (e.getCause() != null) b.append("\n        cause ").append(e.getCause());
		for (StackTraceElement s : e.getStackTrace()) if (n++ < 5) b.append("\n        ").append(s.getClassName().replace("pinkvalley.", "")).append('.').append(s.getMethodName()).append(':').append(s.getLineNumber());
		return b.toString();
	}
}
