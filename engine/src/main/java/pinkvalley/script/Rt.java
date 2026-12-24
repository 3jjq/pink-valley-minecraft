package pinkvalley.script;

import java.lang.invoke.MethodHandles;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import pinkvalley.core.Actor;
import pinkvalley.core.Specials;
import pinkvalley.core.Vec2;
import pinkvalley.core.Vec3;
import pinkvalley.core.ZObject;

/** Called by the generated code. */
public final class Rt {
	private Rt() {}

	public static ZClass classConstant(MethodHandles.Lookup l, String name, Class<?> type) { return Scripts.current.byId(Integer.parseInt(name.substring(1))); }
	public static ZClass findClass(String n) { return Scripts.current.find(n); }
	public static String className(ZClass c) { return c == null ? "none" : c.name; }
	public static ZClass castClass(ZClass c, ZClass want) { return c != null && c.isA(want) ? c : null; }

	/** Name of a function that cannot run. */
	public static RuntimeException missing(String what) { return new UnsupportedOperationException("Not available: " + what); }

	public static Object jump(State s) { return s == null ? State.NO_JUMP : s; }

	public static Object offset(StateInfo i, int n) { return i == null || i.mCallingState == null ? null : i.mCallingState.plus(n); }

	public static State resolveState(Object self, Object invoker, StateInfo info, Object label) {
		if (label == null) return null;
		if (label instanceof State s) return s;
		if (((String) label).isEmpty()) return null;
		ZClass c = ((ZObject) (info != null && info.mStateType != StateInfo.ACTOR && invoker != null ? invoker : self)).zclass;
		return c.findState((String) label, false);
	}

	public static boolean is(Object o, ZClass c) {
		if (c == null) return false;
		if (o instanceof ZClass k) return k.isA(c);
		return o instanceof ZObject z && z.zclass != null && z.zclass.isA(c);
	}

	/** Something that was removed from the game counts as null wherever it is still referred to. */
	public static ZObject live(ZObject o) { return o == null || o.bDestroyed ? null : o; }

	public static Object cast(Object o, ZClass c) { return is(o, c) ? o : null; }
	public static ZObject defaults(ZObject o) { return o.zclass.defaults(); }
	public static ZObject defaultsOf(ZClass c) { return c == null ? null : c.defaults(); }
	public static ZObject create(ZClass c) { return c == null ? null : (ZObject) c.create(); }

	// ---- numbers ----

	public static int toInt(Object o) { return o instanceof Number n ? n.intValue() : o instanceof Boolean b && b ? 1 : 0; }
	public static double toDouble(Object o) { return o instanceof Number n ? n.doubleValue() : 0; }
	public static double unsigned(int i) { return Integer.toUnsignedLong(i); }
	public static boolean near(double a, double b) { return Math.abs(a - b) < 1 / 65536.0; }
	public static double clamp(double v, double a, double b) { return v < a ? a : v > b ? b : v; }
	public static int clamp(int v, int a, int b) { return v < a ? a : v > b ? b : v; }
	public static double sin(double d) { return Math.sin(Math.toRadians(d)); }
	public static double cos(double d) { return Math.cos(Math.toRadians(d)); }
	public static double tan(double d) { return Math.tan(Math.toRadians(d)); }
	public static double asin(double d) { return Math.toDegrees(Math.asin(d)); }
	public static double acos(double d) { return Math.toDegrees(Math.acos(d)); }
	public static double atan(double d) { return Math.toDegrees(Math.atan(d)); }
	public static double atan2(double y, double x) { return Math.toDegrees(Math.atan2(y, x)); }
	public static double vectorangle(double x, double y) { return Math.toDegrees(Math.atan2(y, x)); }
	/** Halves go away from zero, as in C. */
	public static double round(double d) { return d < 0 ? -Math.floor(0.5 - d) : Math.floor(d + 0.5); }
	public static Vec2 vec2(double x, double y) { return new Vec2(x, y); }
	public static Vec3 vec3(double x, double y, double z) { return new Vec3(x, y, z); }
	public static Vec3 vec3(Vec2 v, double z) { return new Vec3(v.x(), v.y(), z); }
	public static Vec3 vec3(Vec2 v) { return new Vec3(v.x(), v.y(), 0); }

	// ---- text ----

	/** Names ignore case, so they are kept in lower case. */
	public static String name(String s) { return s == null || s.isEmpty() ? "none" : s.toLowerCase(Locale.ROOT); }
	/** Same for sounds, where empty means silence. */
	public static String name0(String s) { return s == null ? "" : s.toLowerCase(Locale.ROOT); }
	public static boolean nonEmpty(String s) { return s != null && !s.isEmpty(); }
	public static boolean nonNone(String s) { return s != null && !s.isEmpty() && !s.equals("none") && !s.equals("-"); }
	public static boolean textureValid(String s) { return s != null && !s.isEmpty(); }
	public static boolean sameText(Object a, Object b) { return String.valueOf(a).equalsIgnoreCase(String.valueOf(b)); }
	public static String string(Object o) { return o == null ? "" : o instanceof Double d ? format("%f", d) : o instanceof Vec3 v ? format("(%f, %f, %f)", v.x(), v.y(), v.z()) : o instanceof ZObject z ? z.zclass.displayName : o.toString(); }
	public static int sprite(String s) { return Sprites.id(s); }
	public static int translation(String s) { return pinkvalley.core.Translations.id(s); }

	public static int parseInt(String s) {
		s = s.strip();
		try {
			return s.regionMatches(true, 0, "0x", 0, 2) ? Integer.parseUnsignedInt(s.substring(2), 16) : Integer.parseInt(s);
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/** printf with the C formats the scripts use. */
	public static String format(String f, Object... a) {
		StringBuilder b = new StringBuilder();
		int next = 0;
		for (int i = 0; i < f.length(); i++) {
			char c = f.charAt(i);
			if (c != '%') { b.append(c); continue; }
			int j = i + 1;
			while (j < f.length() && "-+ #0123456789.lh".indexOf(f.charAt(j)) >= 0) j++;
			if (j >= f.length()) { b.append(f, i, j); break; }
			char k = f.charAt(j);
			String spec = f.substring(i, j).replace("l", "").replace("h", "");
			i = j;
			if (k == '%') { b.append('%'); continue; }
			Object v = next < a.length ? a[next++] : null;
			b.append(switch (k) {
				case 'd', 'i', 'u' -> String.format(Locale.ROOT, spec.replaceAll("\\..*", "") + "d", toInt(v));
				case 'x', 'X' -> String.format(Locale.ROOT, spec + k, toInt(v));
				case 'f', 'F', 'g', 'e' -> String.format(Locale.ROOT, spec + (k == 'F' ? 'f' : k), toDouble(v));
				case 'c' -> String.valueOf((char) toInt(v));
				default -> String.format(Locale.ROOT, spec + "s", string(v));
			});
		}
		return b.toString();
	}

	public static int color(int a, int r, int g, int b) { return a << 24 | (r & 255) << 16 | (g & 255) << 8 | b & 255; }

	private static final java.util.Map<String, Integer> COLORS = java.util.Map.of("black", 0, "white", 0xffffff, "red", 0xff0000, "green", 0xff00, "blue", 0xff, "yellow", 0xffff00, "gray", 0xbebebe, "darkred", 0x8b0000, "orange", 0xffa500);

	/** "RR GG BB", "#RRGGBB" or a color name. */
	public static int color(String s) {
		s = s.strip().toLowerCase(Locale.ROOT);
		if (s.isEmpty()) return 0;
		Integer n = COLORS.get(s.replace(" ", ""));
		if (n != null) return n;
		if (s.startsWith("#") && s.length() == 4) return Integer.parseInt("" + s.charAt(1) + s.charAt(1) + s.charAt(2) + s.charAt(2) + s.charAt(3) + s.charAt(3), 16);
		// As in GZDoom, a word that is no color counts as black.
		if (!s.matches("[#0-9a-f ]+")) return 0;
		String[] p = s.split("\\s+");
		if (p.length == 3) return Integer.parseInt(p[0], 16) << 16 | Integer.parseInt(p[1], 16) << 8 | Integer.parseInt(p[2], 16);
		return Integer.parseInt(s.replace("#", ""), 16);
	}

	// ---- line specials ----

	private static final java.util.List<String> SCRIPT_NAMES = new java.util.ArrayList<>();

	/** Named scripts are passed on as negative numbers. */
	public static synchronized int scriptName(String s) {
		String n = name(s);
		int i = SCRIPT_NAMES.indexOf(n);
		if (i < 0) { i = SCRIPT_NAMES.size(); SCRIPT_NAMES.add(n); }
		return -i - 1;
	}

	public static synchronized String scriptName(int n) { return SCRIPT_NAMES.get(-n - 1); }

	public static int special(int special, Object self, int a, int b, int c, int d, int e) { return Specials.run(special, null, (Actor) self, false, a, b, c, d, e); }

	private static final Set<String> SEEN = ConcurrentHashMap.newKeySet();
	/** Prints a message once. */
	public static void warnOnce(String s) { if (SEEN.add(s)) System.err.println("[scripts] " + s); }
}
