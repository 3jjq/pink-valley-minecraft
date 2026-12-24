package pinkvalley;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Assumptions;
import pinkvalley.loader.GameData;
import pinkvalley.loader.Textures;

/** The player's own copy of the original. Tests that need it are reported as skipped when it isn't there. */
public final class Original {
	public static final List<String> MAPS = List.of("a_new_day", "monono", "my_name", "show", "happy", "super", "no_home", "_a_new_day_", "i_want_my_monono",
		"fuck_you_dumbass", "home", "_", "pink", "skin", "__", "thewayaheadfeelslonely", "melancolia", "a_day", "dinoclowns", "pp", "titlemap");
	private static GameData data;
	private static Textures textures;

	public static synchronized GameData data() {
		if (data == null) {
			Path dir = Path.of(System.getProperty("pinkvalley.dir"));
			Assumptions.assumeTrue(Files.exists(dir.resolve("THE_PINK_VALLEY_ENG.pk3")) && Files.exists(dir.resolve("freedoom2.wad")), "original files not found in " + dir);
			data = new GameData(dir.resolve("freedoom2.wad"), dir.resolve("THE_PINK_VALLEY_ENG.pk3"));
		}
		return data;
	}

	public static synchronized Textures textures() {
		if (textures == null) textures = new Textures(data());
		return textures;
	}
}
