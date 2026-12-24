package pinkvalley.core;

import java.util.ArrayList;
import java.util.List;

/** Text the game wants to show. The client takes it out every frame. */
public final class Messages {
	private Messages() {}

	/** Top left, middle of the screen, or only in the log. */
	public enum Place { PICKUP, CENTER, LOG }
	public record Message(Place place, String text) {}

	/**
	 * Text or picture font that a script draws at a fixed place. "type": 0 = plain, 1 = fades out, 2 = typed, 3 = fades in and out.
	 * "extra" holds the optional times and the opacity in the order of the script.
	 */
	public record Hud(String font, String text, double x, double y, int width, int height, int type, int id, int color, double hold, double[] extra) {}
	private static final List<Hud> HUD = new ArrayList<>();
	static synchronized void add(Hud h) { HUD.add(h); }
	public static synchronized List<Hud> takeHud() {
		List<Hud> l = List.copyOf(HUD);
		HUD.clear();
		return l;
	}

	private static final List<Message> WAITING = new ArrayList<>();
	/** GZDoom's own texts that the port can show. The PK3 brings no LANGUAGE lump. */
	private static final java.util.Map<String, String> TEXTS = java.util.Map.of("SECRETMESSAGE", "A secret is revealed!", "TXT_DOES_NOT_WORK", "That doesn't seem to work");

	public static synchronized void add(Place p, String text) {
		if (!text.isEmpty()) WAITING.add(new Message(p, text));
		if (WAITING.size() > 200) WAITING.removeFirst();
	}
	static void log(String text) { add(Place.LOG, text); }

	public static synchronized List<Message> take() {
		List<Message> l = List.copyOf(WAITING);
		WAITING.clear();
		return l;
	}

	/** "$NAME" stands for a text from the language table. */
	static String localize(String s) { return s.startsWith("$") ? TEXTS.getOrDefault(s.substring(1).toUpperCase(java.util.Locale.ROOT), s) : s; }
}
