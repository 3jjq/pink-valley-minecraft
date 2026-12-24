package pinkvalley.core;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import pinkvalley.script.Scripts;

/** Line specials: the actions that lines, things and scripts trigger. */
public final class Specials {
	private Specials() {}

	private static final Map<String, Integer> NUMBERS = new HashMap<>();
	static {
		for (String l : Scripts.resource("specials.txt").split("\n")) {
			String[] p = l.split(" ");
			NUMBERS.put(p[0].toLowerCase(Locale.ROOT), Integer.parseInt(p[1]));
		}
	}

	public static Integer number(String name) { return NUMBERS.get(name); }

	public static int run(int special, Line line, Actor activator, boolean back, int a, int b, int c, int d, int e) {
		throw new UnsupportedOperationException("line special " + special);
	}
}
