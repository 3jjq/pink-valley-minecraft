package pinkvalley.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import pinkvalley.Original;
import pinkvalley.loader.MapInfo;
import pinkvalley.loader.SoundDefs;
import pinkvalley.script.Scripts;

class SpeakerTest {
	private static final class Card implements Speaker.Device {
		static final class V implements Speaker.Voice {
			String lump;
			double gain, right, back;
			boolean over;
			@Override public void set(double g, double p, double r, double u, double b, boolean paused) { gain = g; right = r; back = b; }
			@Override public void stop() { over = true; }
			@Override public boolean over() { return over; }
		}
		final List<V> all = new ArrayList<>();
		final List<String> songs = new ArrayList<>();
		@Override public Speaker.Voice start(String lump, boolean loop, double from) {
			V v = new V();
			v.lump = lump;
			all.add(v);
			return v;
		}
		@Override public void music(String lump) { songs.add(lump); }
		V last() { return all.getLast(); }
		long now() { return all.stream().filter(v -> !v.over).count(); }
	}

	@Test void soundsLikeTheOriginal() {
		Scripts.load(Original.data());
		Card card = new Card();
		Speaker s = new Speaker(SoundDefs.load(Original.data()), card);
		Sounds.out = s;
		MapInfo mi = new MapInfo(Original.data().path("zmapinfo"));
		Level l = Level.open(Original.data(), mi, "a_new_day", mi.skills.getFirst(), null);
		Actor me = Globals.players[0].mo;
		s.update(me, false);
		for (int i = 0; i < 35; i++) l.tick();
		// The level's own script chooses the song.
		assertEquals("d_dm2int", s.song());

		// A thing 100 to the left, then 700 ahead: near = full, half way between 200 and 1200 = (sqrt(10) - 1) / 9.
		me.angle = 90;
		Actor o = l.actors().stream().filter(a -> a != me).findFirst().orElseThrow();
		o.pos = me.pos.plus(new Vec3(-100, 0, 0));
		o.curSector = me.curSector;
		s.play(o, "weapons/shotgf", 2, 0, 1, 1, 0, 0);
		assertEquals(-100, card.last().right, 1e-9);
		assertEquals(1, card.last().gain, 1e-9);
		o.pos = me.pos.plus(new Vec3(0, 700, 0));
		s.update(me, false);
		assertEquals(-700, card.last().back, 1e-9);
		assertEquals((Math.sqrt(10) - 1) / 9, card.last().gain, 1e-9);
		assertTrue(s.playing(o, 2, "WEAPONS/shotgf"));

		// The same slot replaces, slot 0 adds, and only two of a kind may be close to each other.
		long before = card.now();
		s.play(o, "weapons/shotgf", 2, 0, 1, 1, 0, 0);
		assertEquals(before, card.now());
		s.play(o, "weapons/shotgf", 0, 0, 1, 1, 0, 0);
		assertEquals(before + 1, card.now());
		Actor other = l.actors().stream().filter(a -> a != me && a != o).findFirst().orElseThrow();
		other.pos = o.pos;
		other.curSector = o.curSector;
		s.play(other, "weapons/shotgf", 2, 0, 1, 1, 0, 0);
		assertEquals(before + 1, card.now());
		// A repeating one waits for its turn.
		s.play(other, "weapons/shotgf", 3, Sounds.LOOP, 1, 1, 0, 0);
		assertEquals(before + 1, card.now());
		s.stop(o, 0);
		s.update(me, false);
		assertEquals(before + 1, card.now());
		assertTrue(s.playing(other, 3, ""));
		s.stop(o, -1);
		assertFalse(s.playing(o, 0, ""));

		// The PK3 takes away the voice for jumping.
		before = card.all.size();
		s.play(me, "*jump", 2, 0, 1, 1, 0, 0);
		assertEquals(before, card.all.size());
		s.play(me, "*grunt", 2, 0, 1, 1, 0, 0);
		assertEquals(before + 1, card.all.size());

		int songs = card.songs.size();
		s.music("D_DM2INT", 0);
		s.music("no such song", 0);
		assertEquals(songs, card.songs.size());
		s.music("NOMUSIC", 0);
		assertEquals("NOMUSIC", card.songs.getLast());
		s.reset();
		assertEquals(0, card.now());
	}
}
