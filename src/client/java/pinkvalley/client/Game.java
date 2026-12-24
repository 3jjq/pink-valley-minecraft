package pinkvalley.client;

import java.util.Set;
import java.util.TreeMap;
import java.util.Map;
import pinkvalley.client.render.Painter;
import pinkvalley.core.Globals;
import pinkvalley.core.Level;
import pinkvalley.core.PlayerInfo;
import pinkvalley.core.Players;
import pinkvalley.core.Sounds;
import pinkvalley.core.Speaker;
import pinkvalley.loader.Defs;
import pinkvalley.loader.GameData;
import pinkvalley.loader.MapInfo;
import pinkvalley.loader.SoundDefs;
import pinkvalley.loader.Textures;
import pinkvalley.script.Scripts;
import pinkvalley.view.Looks;
import pinkvalley.view.Rotations;
import pinkvalley.view.Scene;
import pinkvalley.view.View;

/** The running game: the clock of 35 tics per second, the current level and its picture. */
public final class Game implements AutoCloseable {
	/** What is read from the original once and stays the same for every level. */
	public record Original(GameData data, MapInfo maps, Looks looks, Rotations rotations, SoundDefs sounds) {
		static Original load(GameData d) {
			if (Scripts.current == null) Scripts.load(d);
			Textures t = new Textures(d);
			return new Original(d, new MapInfo(d.path("zmapinfo")), new Looks(t, new Defs(d, t)), new Rotations(t), SoundDefs.load(d));
		}
	}

	/** Levels that are finished. The others can't be entered yet. */
	public static final Set<String> READY = Set.of("a_new_day", "monono");
	private static final double TIC = 1 / 35.0;

	private final Original original;
	private final Painter painter;
	private final SoundCard card;
	private final Speaker speaker;
	private final Map<String, Integer> errors = new TreeMap<>();
	private Level level;
	private Scene scene;
	private double waiting;

	/** Mouse movement in degrees that no tic has used yet: left and down are positive. */
	double turn, tilt;
	int buttons, forward, side, slot = -1;
	/** The next map, when it isn't ready to be played. */
	String over;

	Game(Original original, String map) {
		this.original = original;
		painter = new Painter(original.looks);
		card = new SoundCard(original.sounds, PlayScreen.byHand);
		speaker = new Speaker(original.sounds, card);
		Sounds.out = speaker;
		open(map);
	}

	public Level level() { return level; }
	public Map<String, Integer> errors() { return errors; }

	private void problem(Throwable e) {
		if (errors.merge(e.toString(), 1, Integer::sum) == 1) PinkValleyClient.LOG.error("Something in the level failed and was removed", e);
	}

	private void show(Level l) {
		level = l;
		scene = new Scene(l, Globals.players[0], original.looks, original.rotations, original.data);
	}

	/** Lets real time pass. True when at least one tic ran. */
	boolean advance(double seconds) {
		// After a long pause the game goes on where it was instead of racing to catch up.
		waiting += Math.min(seconds, 0.25);
		boolean ran = false;
		while (waiting >= TIC && over == null) {
			waiting -= TIC;
			tick();
			ran = true;
		}
		return ran;
	}

	/** The old picture melts away in 320 strips when a level is left: how far each has fallen, 200 = gone. Null = nothing melts. */
	public double[] melt;

	private void startMelting() {
		var r = new java.util.Random();
		melt = new double[320];
		melt[0] = -r.nextInt(16);
		for (int i = 1; i < melt.length; i++) melt[i] = Math.clamp(melt[i - 1] + r.nextInt(3) - 1, -15, 0);
		painter.keep();
	}

	/** 40 steps per second, as GZDoom. The level waits meanwhile. */
	public void melt(double seconds) {
		boolean done = true;
		for (double t = seconds * 40; t > 0; t--) {
			double f = Math.min(t, 1);
			for (int i = 0; i < melt.length; i++) {
				if (melt[i] >= 200) continue;
				done = false;
				melt[i] = melt[i] < 0 ? melt[i] + f : melt[i] < 16 ? melt[i] + (melt[i] + 1) * f : Math.min(melt[i] + 8 * f, 200);
			}
		}
		if (done && seconds > 0) {
			melt = null;
			painter.forget();
		}
	}

	/** One tic. */
	public void tick() {
		if (level.leaveTo != null) {
			if (!READY.contains(level.leaveTo)) {
				over = level.leaveTo;
				return;
			}
			speaker.reset();
			startMelting();
			show(level.next(original.data, original.maps));
		}
		PlayerInfo p = Globals.players[0];
		if (slot >= 0) Players.pick(p, slot);
		slot = -1;
		p.cmd.yaw = (int) Math.round(turn * 65536 / 360);
		p.cmd.pitch = (int) Math.round(-tilt * 65536 / 360);
		turn -= p.cmd.yaw * 360 / 65536.0;
		tilt += p.cmd.pitch * 360 / 65536.0;
		p.cmd.forwardmove = forward;
		p.cmd.sidemove = side;
		p.cmd.buttons = buttons;
		level.tick();
		scene.tick();
	}

	/** Every frame. "paused": the song goes on, as in the original's menu. "away": the window isn't in front, all is silent. */
	public void hear(double loud, double music, boolean paused, boolean away) {
		card.loud = loud;
		card.music = music * speaker.musicVolume();
		card.hold = away;
		speaker.update(Globals.players[0].camera, paused);
	}

	public Painter draw(int width, int height) {
		double t = camera != null ? 1 : Math.clamp(waiting / TIC, 0, 1);
		scene.begin(t);
		try {
			View v = camera != null ? camera : scene.view(turn, tilt);
			painter.draw(scene, v, camera != null ? null : scene.things.hands(Globals.players[0], t, width, height), width, height, t);
		} finally {
			scene.finish();
		}
		return painter;
	}

	// For the tests.
	public void tick(int forward, int side, int buttons) {
		this.forward = forward;
		this.side = side;
		this.buttons = buttons;
		tick();
	}
	public double yaw() { return Globals.players[0].mo.angle; }
	public void face(double yaw, double pitch) {
		Globals.players[0].mo.angle = yaw;
		Globals.players[0].mo.pitch = pitch;
	}
	public Speaker speaker() { return speaker; }
	/** The next moments of the sound, left and right taking turns. */
	public float[] listen(int frames) { return card.hear(frames); }
	/** A camera that replaces the player's eyes. */
	public View camera;
	/** Starts a new game in any level. */
	public void open(String map) {
		Globals.players[0] = null;
		speaker.reset();
		show(Level.open(original.data, original.maps, map, original.maps.skills.getFirst(), this::problem));
	}

	@Override public void close() {
		painter.close();
		card.close();
	}
}
