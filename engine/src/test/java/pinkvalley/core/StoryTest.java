package pinkvalley.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import pinkvalley.Original;
import pinkvalley.loader.MapInfo;
import pinkvalley.loader.SoundDefs;
import pinkvalley.script.Scripts;

/** Plays the story from the first morning on without a picture, only with the keys. */
class StoryTest {
	@Test void fromTheFirstDayOn() {
		Scripts.load(Original.data());
		MapInfo mi = new MapInfo(Original.data().path("zmapinfo"));
		Sounds.out = new Speaker(SoundDefs.load(Original.data()), new Speaker.Device() {
			@Override public Speaker.Voice start(String lump, boolean loop, double from) {
				return new Speaker.Voice() {
					@Override public void set(double g, double p, double r, double u, double b, boolean w) {}
					@Override public void stop() {}
					@Override public boolean over() { return !loop; }
				};
			}
			@Override public void music(String lump) {}
		});
		Globals.players[0] = null;
		Level l = Level.open(Original.data(), mi, "a_new_day", mi.skills.getFirst(), e -> { throw new AssertionError(e); });
		Walker w = new Walker((forward, side, buttons) -> {
			PlayerInfo p = Globals.players[0];
			p.cmd.forwardmove = forward;
			p.cmd.sidemove = side;
			p.cmd.buttons = buttons;
			Globals.level.tick();
			Messages.take().forEach(m -> System.out.println("  message " + m));
		});
		Story.firstDay(w, name -> System.out.printf("%5d %s at %s%n", w.tics, name, Globals.players[0].mo.pos));
		assertEquals("monono", l.leaveTo.toLowerCase());
		l.next(Original.data(), mi);
		Story.monono(w, name -> System.out.printf("%5d %s at %s%n", w.tics, name, Globals.players[0].mo.pos));
		assertEquals("my_name", Globals.level.leaveTo.toLowerCase());
	}
}
