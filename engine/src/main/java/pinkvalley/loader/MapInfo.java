package pinkvalley.loader;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** ZMAPINFO: level order, difficulties, editor numbers and event handlers. */
public final class MapInfo {
	public static final class MapDef {
		public String lump, title, next, secretNext, sky, interMusic;
		public boolean noIntermission, noJump;
	}

	public static final class Skill {
		public String id, name, confirm;
		public int spawnFilter = 3;
		public double damage = 1, ammo = 1, armor = 1, health = 1;
		public boolean noInfighting;
	}

	public final Map<String, MapDef> maps = new LinkedHashMap<>();
	public final List<Skill> skills = new ArrayList<>();
	public final Map<Integer, String> edNums = new HashMap<>();
	public final List<String> handlers = new ArrayList<>(), playerClasses = new ArrayList<>();
	public String firstMap, episodeName;

	public MapInfo(Lump l) {
		Tokens s = new Tokens(l.path(), l.text());
		while (s.more()) {
			String k = s.next().toLowerCase(Locale.ROOT);
			switch (k) {
				case "gameinfo" -> block(s, (key, v) -> {
					switch (key) {
						case "playerclasses" -> playerClasses.addAll(v);
						case "addeventhandlers", "eventhandlers" -> handlers.addAll(v);
						default -> throw s.error("unknown gameinfo key " + key);
					}
				});
				case "doomednums" -> block(s, (key, v) -> edNums.put(Integer.parseInt(key), v.getFirst()));
				case "clearepisodes", "clearskills" -> { }
				case "episode" -> {
					firstMap = s.next();
					block(s, (key, v) -> { if (key.equals("name")) episodeName = v.getFirst(); });
				}
				case "map" -> {
					MapDef m = new MapDef();
					m.lump = s.next().toLowerCase(Locale.ROOT);
					m.title = s.next();
					block(s, (key, v) -> {
						switch (key) {
							case "next" -> m.next = v.getFirst().toLowerCase(Locale.ROOT);
							case "secretnext" -> m.secretNext = v.getFirst().toLowerCase(Locale.ROOT);
							case "sky1" -> m.sky = v.getFirst();
							case "nointermission" -> m.noIntermission = true;
							case "nojump" -> m.noJump = true;
							case "intermusic" -> m.interMusic = v.getFirst();
							default -> throw s.error("unknown map key " + key);
						}
					});
					maps.put(m.lump, m);
				}
				case "skill" -> {
					Skill q = new Skill();
					q.id = s.next();
					block(s, (key, v) -> {
						switch (key) {
							case "spawnfilter" -> q.spawnFilter = switch (v.getFirst().toLowerCase(Locale.ROOT)) {
								case "baby" -> 1;
								case "easy" -> 2;
								case "normal" -> 3;
								case "hard" -> 4;
								case "nightmare" -> 5;
								default -> Integer.parseInt(v.getFirst());
							};
							case "name" -> q.name = v.getFirst();
							case "mustconfirm" -> q.confirm = v.getFirst();
							case "damagefactor" -> q.damage = Double.parseDouble(v.getFirst());
							case "ammofactor" -> q.ammo = Double.parseDouble(v.getFirst());
							case "armorfactor" -> q.armor = Double.parseDouble(v.getFirst());
							case "healthfactor" -> q.health = Double.parseDouble(v.getFirst());
							case "noinfighting" -> q.noInfighting = true;
							case "textcolor" -> { }
							default -> throw s.error("unknown skill key " + key);
						}
					});
					skills.add(q);
				}
				default -> throw s.error("unknown block " + k);
			}
		}
	}

	private interface Entry { void set(String key, List<String> values); }

	/** "key", "key = a, b" or "key = a b" on one line. */
	private static void block(Tokens s, Entry e) {
		s.expect("{");
		while (!s.accept("}")) {
			String k = s.next().toLowerCase(Locale.ROOT);
			List<String> v = new ArrayList<>();
			if (s.accept("=")) {
				v.add(s.next());
				while (s.accept(",") || s.sameLine() && !s.peek().equals("}")) v.add(s.next());
			}
			e.set(k, v);
		}
	}
}
