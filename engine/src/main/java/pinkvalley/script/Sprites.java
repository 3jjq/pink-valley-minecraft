package pinkvalley.script;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Numbers for the four letter sprite names. */
public final class Sprites {
	private static final Map<String, Integer> IDS = new HashMap<>();
	private static final List<String> NAMES = new ArrayList<>();
	/** TNT1 shows nothing, "----" and "####" keep the current sprite. */
	public static final int NOTHING = id("TNT1"), KEEP = id("----"), KEEP2 = id("####");

	private Sprites() {}

	public static synchronized int id(String n) {
		return IDS.computeIfAbsent(n.toUpperCase(java.util.Locale.ROOT), k -> { NAMES.add(k); return NAMES.size() - 1; });
	}

	public static synchronized String name(int id) { return NAMES.get(id); }
}
