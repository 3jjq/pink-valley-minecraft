package pinkvalley.script;

import java.util.Locale;

/** String functions of the scripts. */
public final class Text {
	private Text() {}

	public static int length(String s) { return s.length(); }
	public static int codepointcount(String s) { return s.codePointCount(0, s.length()); }
	public static String left(String s, int n) { return s.substring(0, Math.clamp(n, 0, s.length())); }
	public static String mid(String s, int at, int n) { int a = Math.clamp(at, 0, s.length()); return s.substring(a, (int) Math.min(s.length(), (long) a + Math.max(0, n))); }
	public static String charat(String s, int i) { return i < 0 || i >= s.length() ? "" : s.substring(i, i + 1); }
	public static int byteat(String s, int i) { return i < 0 || i >= s.length() ? 0 : s.charAt(i); }
	public static int charcodeat(String s, int i) { return byteat(s, i); }
	public static int indexof(String s, String x) { return s.indexOf(x); }
	public static int rightindexof(String s, String x) { return s.lastIndexOf(x); }
	public static String makeupper(String s) { return s.toUpperCase(Locale.ROOT); }
	public static String makelower(String s) { return s.toLowerCase(Locale.ROOT); }
	public static String toupper(String s) { return makeupper(s); }
	public static String tolower(String s) { return makelower(s); }
	public static int toint(String s) { return Rt.parseInt(s); }
	public static double todouble(String s) { try { return Double.parseDouble(s.strip()); } catch (NumberFormatException e) { return 0; } }
	public static String filter(String s) { return s; }
	public static String replace(String s, String a, String b) { return s.replace(a, b); }
	public static String substitute(String s, String a, String b) { return s.replace(a, b); }
	public static String truncate(String s, int n) { return left(s, n); }
	public static String remove(String s, int at, int n) { return left(s, at) + mid(s, at + n, Integer.MAX_VALUE); }
	public static String appendformat(String s, String f, Object... a) { return s + Rt.format(f, a); }
}
