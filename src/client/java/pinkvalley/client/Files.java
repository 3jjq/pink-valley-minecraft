package pinkvalley.client;

import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import pinkvalley.loader.GameData;
import pinkvalley.loader.LoadException;

/** Finds and opens the player's copy of the original. */
final class Files {
	static final String PK3 = "THE_PINK_VALLEY_ENG.pk3";
	private static final String[] IWADS = {"doom2.wad", "freedoom2.wad"};
	private static GameData data;

	private Files() {}

	/** Tests point this at another folder; players always use .minecraft/pinkvalley. */
	static Path folder() {
		String test = System.getProperty("pinkvalley.dir");
		return test != null ? Path.of(test) : FabricLoader.getInstance().getGameDir().resolve("pinkvalley");
	}

	static GameData open() {
		if (data != null) return data;
		Path dir = folder(), pk3 = dir.resolve(PK3), iwad = null;
		try {
			java.nio.file.Files.createDirectories(dir);
		} catch (java.io.IOException e) {
			throw new LoadException("Could not create the folder " + dir, e);
		}
		for (String n : IWADS) if (iwad == null && java.nio.file.Files.isRegularFile(dir.resolve(n))) iwad = dir.resolve(n);
		StringBuilder missing = new StringBuilder();
		if (!java.nio.file.Files.isRegularFile(pk3)) missing.append("\n").append(PK3).append(" (The Pink Valley, English version, from the author's ModDB page)");
		if (iwad == null) missing.append("\ndoom2.wad (from your own copy of Doom II) or freedoom2.wad (free, from freedoom.github.io)");
		if (!missing.isEmpty()) throw new LoadException("Put these files into\n" + dir + "\n" + missing);
		return data = new GameData(iwad, pk3);
	}
}
