package pinkvalley.core;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Engine settings the scripts read, with GZDoom's defaults. */
public final class CVars {
	private CVars() {}

	private static final Map<String, Object> VALUES = new HashMap<>();
	static {
		for (Object[] o : new Object[][] {
			{"explodey", 1}, {"sv_infiniteammo", false}, {"sv_infiniteinventory", false}, {"sv_noweaponspawn", false}, {"sv_weaponstay", false}, {"sv_doubleammo", false}, {"sv_nohealth", false},
			{"sv_noarmor", false}, {"sv_noitems", false}, {"sv_itemrespawn", false}, {"sv_respawnsuper", false}, {"sv_weapondrop", false}, {"sv_dontcheckammo", false}, {"sv_unlimited_pickup", false},
			{"sv_noautoaim", false}, {"sv_barrelrespawn", false}, {"sv_nojump", false}, {"sv_nocrouch", false}, {"sv_degeneration", false}, {"sv_killbossmonst", false}, {"sv_fastmonsters", false},
			{"sv_spawnfarthest", false}, {"sv_portal_recursions", 4}, {"sv_dropstyle", 0}, {"sv_smartaim", 0}, {"sv_aircontrol", 0.00390625}, {"sv_gravity", 800.0}, {"sv_fallingdamage", 0},
			{"sv_corpsequeuesize", -1}, {"sv_showwarnings", false}, {"sv_losefrag", false}, {"sv_oldfalling", false}, {"sv_smoothfloat", 0.0}, {"infighting", 0}, {"deathmatch", 0}, {"alwaysapplydmflags", false}, {"teamplay", 0},
			{"teamdamage", 0.0}, {"cl_run", true}, {"cl_doautoaim", false}, {"cl_bloodtype", 0}, {"cl_pufftype", 0}, {"cl_rockettrails", 1}, {"cl_showsecretmessage", true}, {"cl_custominvulmapcolor1", 0},
			{"compatflags", 0}, {"compatflags2", 0}, {"developer", 0}, {"r_visibility", 8.0}, {"r_drawplayersprites", true}, {"addrocketexplosion", false}, {"cl_missiledecals", true}, {"wi_noautostartmap", false},
			{"show_obituaries", true}, {"chase_dist", 90.0}, {"chase_height", -8.0}, {"m_quickexit", false}, {"am_cheat", 0}, {"displaynametags", 0}, {"nametagcolor", 5}, {"forcewater", false}, {"nomonsterinterpolation", false},
			{"dimamount", -1.0}, {"dimcolor", 0xffd700}, {"disableautosave", 0}, {"saveloadconfirmation", true}, {"gl_brightfog", false}, {"sv_noextraammo", false}, {"splashfactor", 1.0}, {"sv_ammofactor", 1.0}, {"sv_coopsharekeys", false}, {"sv_respawnprotect", false}, {"sv_novertspread", false}, {"sv_nomonsters", false}, {"sv_noexit", false}, {"sv_localitems", false},
			{"sv_forcerespawn", false}, {"sv_disableautohealth", false}, {"sv_cooploseinventory", false}, {"snd_footstepvolume", 1.0}, {"sv_coophalveammo", false}, {"sv_cooploseammo", false}, {"sv_cooplosearmor", false}, {"sv_cooplosekeys", false},
			{"sv_cooplosepowerups", false}, {"sv_cooploseweapons", false}, {"sv_nobfgaim", false}, {"sv_nolocaldrops", false}, {"sv_norespawn", false}, {"sv_singleplayerrespawn", false}, {"weaponsquat", 0}}) VALUES.put((String) o[0], o[1]);
	}

	public static boolean exists(String n) { return VALUES.containsKey(n); }
	public static Object get(String n) { return VALUES.get(n); }
	public static void set(String n, Object v) { VALUES.put(n.toLowerCase(Locale.ROOT), v); }
}
