package pinkvalley.core;

/** Global variables of the scripts. There is one running game at a time. */
public final class Globals {
	private Globals() {}

	public static Level level;
	public static final PlayerInfo[] players = new PlayerInfo[8];
	public static final boolean[] playeringame = new boolean[8];
	public static int consoleplayer, gametic, gamestate, validcount, Net_Arbitrator;
	public static boolean multiplayer, netgame, demoplayback, automapactive, viewactive = true;
	public static int LocalViewPitch;
	public static StatusBar StatusBar = new StatusBar();
	public static final GameInfoStruct gameinfo = new GameInfoStruct();
	public static final DehInfo deh = new DehInfo();
	/** Stands for "no weapon change pending". */
	public static Actor WP_NOCHANGE;
	public static String skyflatnum = "F_SKY1";

	public static final class GameInfoStruct {
		public int gametype = 1, defKickback = 100, defaultdropstyle = 1, defaultbloodcolor = 0x680000;
		public double gibfactor = 1, telefogheight = 0, Armor2Percent = 0.5;
		public final double[] normforwardmove = {0x19, 0x32}, normsidemove = {0x18, 0x28};
		public String ArmorIcon1 = "", ArmorIcon2 = "";
		public String backpacktype = "backpack", BasicArmorClass = "basicarmor", HexenArmorClass = "hexenarmor";
	}

	public static final class DehInfo {
		public int MaxSoulsphere = 200, ExplosionStyle = 255, NoAutofreeze, BFGCells = 40, BlueAC = 2, MaxHealth = 200;
		public double ExplosionAlpha = 2 / 3.0;
	}
}
