package pinkvalley.core;

import java.util.Locale;
import pinkvalley.script.Defaults;

/** Render styles by their name in map files. */
final class Styles {
	private Styles() {}

	static int number(String name) { return Defaults.style(name.toLowerCase(Locale.ROOT)); }
}
