package pinkvalley.core;

import java.util.ArrayList;
import java.util.List;

/** Color translations, numbered in the order they appear. 0 means none. */
public final class Translations {
	private Translations() {}

	private static final List<String> LIST = new ArrayList<>(List.of(""));

	public static synchronized int id(String text) {
		int i = LIST.indexOf(text);
		if (i < 0) { i = LIST.size(); LIST.add(text); }
		return i;
	}

	public static synchronized String text(int id) { return LIST.get(id); }
}
