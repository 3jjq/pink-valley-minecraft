package pinkvalley.core;

import pinkvalley.script.Rt;

/** Functions of the script structs Console, StringTable and StringStruct. */
public final class Statics {
	private Statics() {}

	public static void HideConsole() {}
	public static void Printf(String f, Object[] args) { Messages.add(Messages.Place.PICKUP, Rt.format(f, args)); }
	public static String Localize(String s, boolean prefixed) { return Messages.localize(prefixed ? s : "$" + s); }
	public static String Format(String f, Object[] args) { return Rt.format(f, args); }

	/** GZDoom defines one damage type like that, the mod none. */
	public static boolean IgnoreArmor(String type) { return type.equals("drowning"); }
}
