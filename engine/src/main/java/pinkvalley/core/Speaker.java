package pinkvalley.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import pinkvalley.loader.SoundDefs;

/** Decides which sounds are heard, how loud and from where, as GZDoom's s_sound.cpp does. The Device only plays them. */
public final class Speaker implements Sounds.Out {
	/** The sound card. */
	public interface Device {
		/** "from" in seconds. */
		Voice start(String lump, boolean loop, double from);
		/** Repeats until the next call; "" is silence. */
		void music(String lump);
	}

	public interface Voice {
		/** Right, up and back tell the direction as seen by the listener; how far away it is only counts in "gain". */
		void set(double gain, double pitch, double right, double up, double back, boolean paused);
		void stop();
		boolean over();
	}

	private static final class Channel {
		Object source;
		int slot, flags;
		String asked;
		SoundDefs.Sound sound;
		double volume, fades, pitch, near, far;
		/** Null while a repeating sound waits for others to end. */
		Voice voice;
	}

	private static final int CHANNELS = 128;
	private final SoundDefs defs;
	private final Device device;
	private final List<Channel> channels = new ArrayList<>();
	/** Not the simulation's own chance, so that sounds never change what happens. */
	private final Random random = new Random();
	private Actor listener;
	private boolean paused;
	private String song = "";
	private double musicVolume = 1;

	public Speaker(SoundDefs defs, Device device) {
		this.defs = defs;
		this.device = device;
	}

	/** What a script asked for, 0 to 1. */
	public double musicVolume() { return musicVolume; }
	public String song() { return song; }
	/** The names of the sounds that can be heard now. */
	public synchronized List<String> heard() { return channels.stream().filter(c -> c.voice != null).map(c -> c.asked).toList(); }

	/** A new level begins: everything is silent. */
	public synchronized void reset() {
		for (Channel c : channels) if (c.voice != null) c.voice.stop();
		channels.clear();
		listener = null;
		musicVolume = 1;
		music("", 0);
	}

	/** Every frame: what moves is heard from its new place. */
	public synchronized void update(Actor listener, boolean paused) {
		this.listener = listener;
		this.paused = paused;
		channels.removeIf(c -> c.voice != null && c.voice.over());
		for (Channel c : List.copyOf(channels)) {
			if (c.voice == null && !tooMany(c)) begin(c, 0);
			if (c.voice != null) place(c);
		}
	}

	private Vec3 position(Object source, int flags) {
		Vec3 me = listener == null ? Vec3.ZERO : listener.pos;
		if (source instanceof Actor a) return (flags & Sounds.LISTENER_Z) != 0 ? new Vec3(a.pos.x(), a.pos.y(), me.z()) : a.pos;
		if (source instanceof Sector s) return new Vec3(s.centerspot.x(), s.centerspot.y(), me.z());
		return me;
	}

	private static double squared(Vec3 a, Vec3 b) {
		double x = a.x() - b.x(), y = a.y() - b.y(), z = a.z() - b.z();
		return x * x + y * y + z * z;
	}

	/** How much of a sound is left at a distance. */
	static double fade(double distance, double near, double far) {
		if (distance <= near) return 1;
		return distance >= far ? 0 : (Math.pow(10, (far - distance) / (far - near)) - 1) / 9;
	}

	// shortcut: sounds don't come through portals and aren't muffled under water, add both when a map with them becomes playable.
	private void place(Channel c) {
		boolean stop = paused && (c.flags & (Sounds.UI | Sounds.NO_PAUSE)) == 0;
		if (c.fades <= 0 || c.source == null || listener == null) {
			c.voice.set(c.volume, c.pitch, 0, 0, 0, stop);
			return;
		}
		Vec3 p = position(c.source, c.flags);
		double x = p.x() - listener.pos.x(), y = p.y() - listener.pos.y(), a = Math.toRadians(listener.angle), cos = Math.cos(a), sin = Math.sin(a);
		c.voice.set(c.volume * fade(Math.sqrt(squared(p, listener.pos)) * c.fades, c.near, c.far), c.pitch, x * sin - y * cos, p.z() - listener.pos.z(), -(x * cos + y * sin), stop);
	}

	/** True when as many as allowed already play around there. */
	private boolean tooMany(Channel n) {
		SoundDefs.Sound s = n.sound;
		if (s.singular != null) for (Channel c : channels) if (c != n && defs.find(c.asked) == s) return true;
		int limit = first(defs.find(n.asked)).limit;
		if (limit <= 0 || n.source == null || n.source == listener) return false;
		Vec3 at = position(n.source, n.flags);
		int count = 0;
		// The newest first, as in the original: it matters for the next rule.
		for (int i = channels.size() - 1; i >= 0 && count < limit; i--) {
			Channel c = channels.get(i);
			if (c == n || c.voice == null || c.sound != s) continue;
			// A thing may always start its own sound again.
			if (c.source == n.source && c.slot == n.slot) return false;
			double f = Math.min(c.fades, n.fades), r = first(defs.find(n.asked)).range;
			if (f <= 0 || squared(position(c.source, c.flags), at) <= r * r / f) count++;
		}
		return count >= limit;
	}

	/** Another name for a sound uses the limit and pitch of the sound behind it. */
	private SoundDefs.Sound first(SoundDefs.Sound s) {
		for (int i = 0; i < 10 && s.limit < 0 && s.random != null; i++) {
			SoundDefs.Sound n = defs.find(s.random.getFirst());
			if (n == null) break;
			s = n;
		}
		return s;
	}

	private void begin(Channel c, double from) {
		if (channels.stream().filter(o -> o.voice != null).count() >= CHANNELS) return;
		c.voice = device.start(c.sound.lump, (c.flags & Sounds.LOOP) != 0, from);
	}

	@Override public synchronized void play(Object source, String name, int slot, int flags, double volume, double fades, double pitch, double from) {
		if (source instanceof Actor a && (a.bDestroyed || a.curSector != null && a.curSector.silent)) return;
		if ((flags & Sounds.LOCAL) != 0) {
			if (source != listener) return;
			source = null;
			fades = 0;
		}
		if ((flags & Sounds.NO_STOP) != 0 && playing(source, slot, name)) return;
		SoundDefs.Sound s = defs.find(name);
		if (s == null) return;
		Channel c = new Channel();
		c.volume = Math.min(volume * s.volume, 1);
		if (c.volume <= 0) return;
		SoundDefs.Sound first = s;
		for (int i = 0; s.random != null; i++) {
			if (i == 10 || s.random.isEmpty()) return;
			s = defs.find(s.random.get(random.nextInt(s.random.size())));
			if (s == null) return;
			if (first.limit < 0) first = s;
		}
		if (s.lump == null || defs.lump(s.lump) == null) return;
		c.source = source;
		c.slot = slot;
		c.flags = flags;
		c.asked = name;
		c.sound = s;
		c.fades = fades * s.attenuation;
		c.near = s.rolloffMin == 0 ? defs.near : s.rolloffMin;
		c.far = s.rolloffMin == 0 ? defs.far : s.rolloffMax;
		c.pitch = pitch > 0 ? pitch : first.pitchMin <= 0 ? 1 : first.pitchMin + random.nextDouble() * Math.max(0, first.pitchMax - first.pitchMin);
		boolean wait = tooMany(c);
		if (wait && (flags & Sounds.LOOP) == 0) return;
		// One sound for each slot of a thing; slot 0 takes any number.
		if (slot != 0) stop(source, slot);
		if (!wait) begin(c, from);
		if (c.voice == null && (flags & Sounds.LOOP) == 0) return;
		channels.add(c);
		if (c.voice != null) place(c);
	}

	@Override public synchronized void stop(Object source, int slot) {
		channels.removeIf(c -> {
			if (c.source != source || slot >= 0 && c.slot != slot) return false;
			if (c.voice != null) c.voice.stop();
			return true;
		});
	}

	@Override public synchronized void volume(Object source, int slot, double volume) {
		for (Channel c : channels) if (c.source == source && (slot == -1 || c.slot == slot)) c.volume = Math.clamp(volume, 0, 1);
	}

	@Override public synchronized void pitch(Object source, int slot, double pitch) {
		for (Channel c : channels) if (c.source == source && c.slot == slot) c.pitch = pitch;
	}

	@Override public synchronized boolean playing(Object source, int slot, String name) {
		for (Channel c : channels)
			if (c.source == source && (slot <= 0 || c.slot == slot) && (name.isEmpty() || c.asked.equalsIgnoreCase(name)) && (c.voice == null || !c.voice.over())) return true;
		return false;
	}

	@Override public boolean exists(String name) { return defs.find(name) != null; }

	@Override public synchronized void music(String name, int order) {
		// "*" is the level's own music, and no map of The Pink Valley names one.
		if (name.equals("*")) name = "";
		// An unknown song changes nothing, and the same song goes on instead of starting again.
		if (name.equalsIgnoreCase(song) || !name.isEmpty() && defs.music(name) == null) return;
		song = name;
		device.music(name);
	}

	@Override public void musicVolume(double volume) { musicVolume = Math.clamp(volume, 0, 1); }
}
