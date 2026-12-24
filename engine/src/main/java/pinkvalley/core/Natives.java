package pinkvalley.core;

import java.util.Map;

/** Which script class or struct has which Java class. */
public final class Natives {
	private Natives() {}

	public static final Map<String, Class<?>> CLASSES = Map.ofEntries(Map.entry("_", Globals.class), Map.entry("basestatusbar", StatusBar.class), Map.entry("thinker", Thinker.class), Map.entry("actor", Actor.class), Map.entry("sector", Sector.class), Map.entry("line", Line.class),
		Map.entry("side", Side.class), Map.entry("vertex", Vertex.class), Map.entry("secplane", Plane.class), Map.entry("levellocals", Level.class), Map.entry("playerinfo", PlayerInfo.class), Map.entry("usercmd", UserCmd.class),
		Map.entry("psprite", PSprite.class), Map.entry("weaponslots", WeaponSlots.class), Map.entry("thinkeriterator", ThinkerIterator.class), Map.entry("state", pinkvalley.script.State.class), Map.entry("console", Statics.class), Map.entry("stringtable", Statics.class),
		Map.entry("stringstruct", Statics.class), Map.entry("worldevent", WorldEvent.class), Map.entry("staticeventhandler", EventHandler.class), Map.entry("ftranslatedlinetarget", FTranslatedLineTarget.class), Map.entry("fcheckposition", FCheckPosition.class), Map.entry("flinetracedata", FLineTraceData.class),
		Map.entry("lookexparams", LookExParams.class), Map.entry("dropitem", DropItem.class), Map.entry("f3dfloor", F3DFloor.class), Map.entry("gameinfostruct", Globals.GameInfoStruct.class), Map.entry("dehinfo", Globals.DehInfo.class), Map.entry("damagetypedefinition", Statics.class));
}
