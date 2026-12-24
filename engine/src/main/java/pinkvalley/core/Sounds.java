package pinkvalley.core;

/** Sounds the simulation wants to be heard. The client sets "out"; without it the game is silent. */
public final class Sounds {
	private Sounds() {}

	/** How fast sounds fade with distance. */
	public static final double NONE = 0, NORMAL = 1, IDLE = 1.001, STATIC = 3;
	public static final int AUTO = 0, WEAPON = 1, VOICE = 2, ITEM = 3, BODY = 4;

	/** Bits of "flags". */
	public static final int LISTENER_Z = 8, MAYBE_LOCAL = 16, UI = 32, NO_PAUSE = 64, LOOP = 256, NO_STOP = 4096, LOCAL = 16384;

	public interface Out {
		/** "source" is an Actor, a Sector or null for the whole level. */
		void play(Object source, String sound, int channel, int flags, double volume, double attenuation, double pitch, double start);
		void stop(Object source, int channel);
		void volume(Object source, int channel, double volume);
		void pitch(Object source, int channel, double pitch);
		boolean playing(Object source, int channel, String sound);
		/** Whether a sound is defined, for names like "*pain50-fire". */
		boolean exists(String sound);
		/** "*" is the level's own music, "" silence. */
		default void music(String name, int order) {}
		default void musicVolume(double volume) {}
	}

	private static final Out SILENT = new Out() {
		@Override public void play(Object source, String sound, int channel, int flags, double volume, double attenuation, double pitch, double start) {}
		@Override public void stop(Object source, int channel) {}
		@Override public void volume(Object source, int channel, double volume) {}
		@Override public void pitch(Object source, int channel, double pitch) {}
		@Override public boolean playing(Object source, int channel, String sound) { return false; }
		@Override public boolean exists(String sound) { return false; }
	};

	public static Out out = SILENT;

	static void play(Object source, String sound, int channel, int flags, double volume, double attenuation, double pitch, double start) {
		if (!sound.isEmpty() && !sound.equals("none")) out.play(source, sound, channel, flags, volume, attenuation, pitch, start);
	}

	/** Channel -1 = any. */
	static boolean playing(Object source, int channel, String sound) { return out.playing(source, channel, sound); }
}
