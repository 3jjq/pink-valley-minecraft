package pinkvalley.loader;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** SNDINFO: logical names to lumps, random groups, player sounds and per sound settings. */
public final class SoundDefs {
	public static final class Sound {
		public String lump;
		public List<String> random;
		public double volume = 1, pitchMin, pitchMax, rolloffMin, rolloffMax, attenuation = 1;
		/** How many may play within "range" of each other. 0 = any number, -1 = ask the sound behind a random or other name. */
		public int limit = 2;
		public double range = 256;
		public String singular;
	}

	private final Map<String, Sound> sounds = new HashMap<>();
	private final GameData data;
	/** Random pitch range in ZDoom's units; 0 = off. */
	public int pitchShift;
	/** Up to "near" a sound has its full volume, from "far" on it is silent. */
	public double near, far;

	public SoundDefs(GameData data, String... texts) {
		this.data = data;
		for (int i = 0; i < texts.length; i++) parse("sndinfo " + i, texts[i]);
	}

	private Sound sound(String n) {
		return sounds.computeIfAbsent(n.toLowerCase(Locale.ROOT), k -> new Sound());
	}

	private void parse(String file, String text) {
		Tokens s = new Tokens(file, text);
		int skipDepth = 0;
		while (s.more()) {
			String k = s.next();
			String key = k.toLowerCase(Locale.ROOT);
			if (skipDepth > 0) {
				if (key.startsWith("$if")) skipDepth++;
				if (key.equals("$endif")) skipDepth--;
				continue;
			}
			switch (key) {
				case "$ifdoom" -> { }
				case "$ifheretic", "$ifhexen", "$ifstrife", "$ifchex" -> skipDepth = 1;
				case "$endif" -> { }
				case "$random" -> {
					Sound q = sound(s.next());
					q.lump = null;
					q.random = new ArrayList<>();
					q.limit = -1;
					s.expect("{");
					while (!s.accept("}")) q.random.add(s.next());
				}
				case "$alias" -> {
					Sound q = sound(s.next());
					q.lump = null;
					q.random = new ArrayList<>(List.of(s.next()));
					q.limit = -1;
				}
				case "$playersound" -> { String c = s.next(), g = s.next(), n = s.next(); alias(c, g, n, s.next(), true); }
				case "$playersounddup", "$playeralias" -> { String c = s.next(), g = s.next(), n = s.next(); alias(c, g, n, s.next(), key.equals("$playersound")); }
				case "$playercompat" -> { String c = s.next(), g = s.next(), n = s.next(); sound(s.next()).random = List.of("player/" + c + "/" + g + "/" + n); }
				case "$limit" -> { Sound q = sound(s.next()); q.limit = s.integer(); if (s.sameLine()) q.range = s.number(); }
				case "$volume" -> sound(s.next()).volume = s.number();
				case "$attenuation" -> sound(s.next()).attenuation = s.number();
				case "$singular" -> { String n = s.next(); sound(n).singular = n; }
				case "$pitchshift" -> { s.next(); s.next(); }
				case "$pitchset" -> { Sound q = sound(s.next()); q.pitchMin = q.pitchMax = s.number(); if (s.sameLine()) q.pitchMax = s.number(); }
				case "$pitchshiftrange" -> pitchShift = s.integer();
				case "$rolloff" -> {
					String n = s.next();
					if (Character.isLetter(s.peek().charAt(0))) s.next();
					double a = s.number(), b = s.number();
					if (n.equals("*")) { near = a; far = b; }
					else { Sound q = sound(n); q.rolloffMin = a; q.rolloffMax = b; }
				}
				case "$musicvolume" -> { s.next(); s.next(); }
				case "$musicalias", "$mididevice" -> { while (s.sameLine()) s.next(); }
				case "$ambient" -> { while (s.sameLine()) s.next(); }
				case "$edfoverride", "$archivepath" -> { while (s.sameLine()) s.next(); }
				default -> {
					if (k.startsWith("$")) throw s.error("unknown command " + k);
					s.accept("=");
					if (!s.sameLine()) throw s.error("sound " + k + " has no lump");
					Sound q = sound(k);
					q.lump = s.next();
					q.random = null;
					if (q.limit < 0) q.limit = 2;
				}
			}
		}
	}

	private void alias(String c, String g, String n, String target, boolean lump) {
		Sound q = sound("player/" + c + "/" + g + "/" + n);
		if (lump) { q.lump = target; q.random = null; }
		else { q.lump = null; q.random = List.of(target); q.limit = -1; }
	}

	/** Null when the name is neither defined nor a lump. Undefined names fall back to the lump itself, as in ZDoom. */
	public Sound find(String name) {
		if (name == null || name.isEmpty() || name.equalsIgnoreCase("none")) return null;
		Sound q = sounds.get(name.toLowerCase(Locale.ROOT));
		if (q != null) return q;
		// The Pink Valley has one player class with GZDoom's default voice.
		if (name.startsWith("*")) return playerSound("player", "male", name);
		if (lump(name) == null) return null;
		q = sound(name);
		q.lump = name;
		return q;
	}

	/** Player sounds ("*pain") look in the class first, then in ZDoom's default class. */
	public Sound playerSound(String cls, String gender, String name) {
		Sound q = sounds.get(("player/" + cls + "/" + gender + "/" + name).toLowerCase(Locale.ROOT));
		return q != null ? q : sounds.get(("player/player/male/" + name).toLowerCase(Locale.ROOT));
	}

	public Lump lump(String name) {
		if (name == null) return null;
		if (name.indexOf('/') >= 0) {
			Lump l = data.path(name);
			if (l != null) return l;
		}
		String n = name.length() > 8 ? name.substring(0, 8) : name;
		Lump l = data.find(n, Lump.Ns.SOUNDS);
		return l != null ? l : data.find(n);
	}

	/** A song by its lump name; only the first 8 letters count. */
	public Lump music(String name) {
		String n = name.length() > 8 ? name.substring(0, 8) : name;
		Lump l = data.find(n, Lump.Ns.MUSIC);
		return l != null ? l : data.find(n);
	}

	/** GZDoom's own list first, then the one of the PK3. */
	public static SoundDefs load(GameData data) {
		try (var in = SoundDefs.class.getResourceAsStream("/gzdoom/sndinfo.txt")) {
			return new SoundDefs(data, new String(in.readAllBytes(), java.nio.charset.StandardCharsets.ISO_8859_1), data.find("SNDINFO").text());
		} catch (java.io.IOException e) {
			throw new LoadException("GZDoom's sound list is missing in the mod", e);
		}
	}

	public Map<String, Sound> all() { return sounds; }
}
