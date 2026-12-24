package pinkvalley.core;

import java.util.function.Consumer;

/** What has to happen in the levels, played with the keys. "seen" is called at moments worth a picture. */
public final class Story {
	private Story() {}

	private static Speaker speaker() { return (Speaker) Sounds.out; }
	private static Actor me() { return Globals.players[0].mo; }
	private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what + " (tic " + Globals.level.maptime + ", at " + me().pos + ")"); }
	private static void song(String name) { check(speaker().song().equalsIgnoreCase(name), "the song should be " + name + ", but it is " + speaker().song()); }
	private static boolean has(String item) { for (Actor i = me().inv; i != null; i = i.inv) if (i.zclass.name.equalsIgnoreCase(item)) return true; return false; }
	private static Actor thing(String type) { return Globals.level.actors().stream().filter(a -> a.zclass.name.equalsIgnoreCase(type) && a.health > 0).findFirst().orElse(null); }
	private static void speed(double s) { check(Math.abs(me().speed - s) < 0.001, "the speed should be " + s + ", but it is " + me().speed); }

	/** A_NEW_DAY: waking up, the house, the street, the bus. */
	public static void firstDay(Walker w, Consumer<String> seen) {
		w.rest(35);
		song("d_dm2int");
		speed(0.1);
		check(!has("isplaying"), "the HUD is hidden");
		seen.accept("wakes up");
		w.use(52);
		w.rest(40);
		seen.accept("behind the first door");
		w.use(12509);
		check(me().pos.y() < 4344, "the front door takes a moment");
		w.until("he stands outside", 60, () -> me().pos.y() > 4344);
		seen.accept("outside");
		w.rest(70);
		song("OTRODIA");
		speed(0.4);
		check(has("PIBTAR"), "he has the bus ticket");
		w.rest(35);
		seen.accept("the bus ticket");
		w.hit(thing("P"), 40, "the bus takes the ticket", 100, () -> thing("P") == null || thing("P").health <= 0);
		seen.accept("the bus takes the ticket");
		w.until("he is on the bus", 120, () -> speaker().song().equalsIgnoreCase("11RB"));
		speed(0.1);
		check(!has("PIBTAR"), "the ticket is gone");
		w.rest(20);
		seen.accept("on the bus");
		w.cross(14656);
		speed(0);
		seen.accept("the brown back seat");
		w.until("the level ends", 150, () -> Globals.level.leaveTo != null);
	}

	/** MONONO: Ella's street and house. */
	public static void monono(Walker w, Consumer<String> seen) {
		w.rest(35);
		speed(0.3);
		song("d_dm2int");
		check(!has("isplaying"), "the HUD is hidden");
		seen.accept("the street of Ella");
		w.cross(4382);
		w.rest(5);
		seen.accept("in the pink house");
		w.cross(14065);
		w.rest(2);
		song("NOMUSIC");
		speed(0.1);
		seen.accept("the music is gone");
		if (!has("TRAUMA")) w.cross(14064);
		w.rest(35);
		check(has("TRAUMA"), "he takes out the hammer");
		seen.accept("the hammer");
		w.hit(thing("ELLA1"), 60, "the first hit", 200, () -> thing("ELLA1") == null);
		w.rest(35);
		seen.accept("after the first hit");
		w.hit(thing("ELLA2"), 60, "the second hit", 200, () -> thing("ELLA2") == null);
		w.rest(35);
		seen.accept("after the second hit");
		w.hit(thing("ELLA3"), 60, "the third hit", 200, () -> thing("ELLA3") == null);
		w.rest(60);
		check(thing("ELLAM") != null, "she lies there");
		seen.accept("after the third hit");
		// Nothing more happens until he goes on through the doorway.
		w.cross(13457);
		int end = Globals.level.maptime;
		w.until("he lowers the hammer", 300, () -> me().player.readyWeapon != null && me().player.readyWeapon.zclass.name.equalsIgnoreCase("BLOCKWEA"));
		seen.accept("the hammer is down");
		w.until("the level ends", 400, () -> Globals.level.leaveTo != null);
		check(Globals.level.maptime - end >= 370, "the end takes its time");
	}
}
