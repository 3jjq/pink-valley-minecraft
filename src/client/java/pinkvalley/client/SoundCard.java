package pinkvalley.client;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ShortBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.sounds.JOrbisAudioStream;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTThreadLocalContext;
import org.lwjgl.openal.SOFTLoopback;
import org.lwjgl.openal.SOFTSourceSpatialize;
import org.lwjgl.system.MemoryUtil;
import pinkvalley.core.Speaker;
import pinkvalley.loader.Audio;
import pinkvalley.loader.Lump;
import pinkvalley.loader.SoundDefs;

/**
 * Plays sounds through OpenAL, as GZDoom does. It has its own thread, device and context, so Minecraft's own sound engine is never touched
 * and long songs are decoded while they play.
 */
final class SoundCard implements Speaker.Device, AutoCloseable {
	/** GZDoom's default: music is half as loud as sounds. */
	private static final double MUSIC = 0.5;
	/** Longer files are decoded when they are needed. */
	private static final int LONG = 1 << 20;

	private final SoundDefs defs;
	private final boolean silent;
	private final Map<String, CompletableFuture<Audio>> decoded = new ConcurrentHashMap<>();
	private final ConcurrentLinkedQueue<Runnable> work = new ConcurrentLinkedQueue<>();
	private final Thread thread;
	private volatile boolean closed;
	/** Set every frame. */
	volatile double loud = 1, music = 1;
	volatile boolean hold;

	// Only the sound thread uses what follows.
	private final Map<String, Integer> buffers = new HashMap<>();
	private final List<Voice> voices = new ArrayList<>();
	private final Deque<Integer> free = new ArrayDeque<>();
	private Audio.Song song;
	private int player;

	/** "silent": the mix can only be read with hear(), for tests. */
	SoundCard(SoundDefs defs, boolean silent) {
		this.defs = defs;
		this.silent = silent;
		thread = new Thread(this::run, "Pink Valley sound");
		thread.setDaemon(true);
		thread.start();
	}

	private static final class Voice implements Speaker.Voice {
		private final String lump;
		private final boolean loop;
		private final double from;
		private volatile double gain, pitch = 1, right, up, back;
		private volatile boolean paused, stop, over;
		private int source;
		private boolean waits;

		Voice(String lump, boolean loop, double from) {
			this.lump = lump;
			this.loop = loop;
			this.from = from;
		}

		@Override public void set(double gain, double pitch, double right, double up, double back, boolean paused) {
			this.gain = gain;
			this.pitch = pitch;
			this.right = right;
			this.up = up;
			this.back = back;
			this.paused = paused;
		}
		@Override public void stop() { stop = true; }
		@Override public boolean over() { return over; }
	}

	static Audio ogg(byte[] d) {
		try (JOrbisAudioStream in = new JOrbisAudioStream(new ByteArrayInputStream(d))) {
			ShortBuffer s = in.readAll().asShortBuffer();
			short[] out = new short[s.remaining()];
			s.get(out);
			return new Audio(out, in.getFormat().getChannels(), (int) in.getFormat().getSampleRate());
		} catch (IOException e) {
			throw new pinkvalley.loader.LoadException("Damaged Ogg file", e);
		}
	}

	private CompletableFuture<Audio> decode(String lump) {
		return decoded.computeIfAbsent(lump, k -> CompletableFuture.supplyAsync(() -> Audio.decode(defs.lump(k).bytes(), SoundCard::ogg)));
	}

	@Override public Speaker.Voice start(String lump, boolean loop, double from) {
		Voice v = new Voice(lump, loop, from);
		work.add(() -> voices.add(v));
		return v;
	}

	@Override public void music(String lump) {
		byte[] d = lump.isEmpty() ? null : defs.music(lump).bytes();
		work.add(() -> {
			AL10.alSourceStop(player);
			for (; queued > 0; queued--) AL10.alDeleteBuffers(AL10.alSourceUnqueueBuffers(player));
			song = null;
			if (d != null) try {
				song = new Audio.Song(d, SoundCard::ogg);
			} catch (RuntimeException e) {
				PinkValleyClient.LOG.error("The song {} can't be played", lump, e);
			}
		});
	}

	/** The next moments of the mix, left and right taking turns. Only with "silent". */
	float[] hear(int frames) {
		CompletableFuture<float[]> out = new CompletableFuture<>();
		work.add(() -> {
			float[] mix = new float[frames * 2], part = new float[2048];
			long device = ALC10.alcGetContextsDevice(EXTThreadLocalContext.alcGetThreadContext());
			for (int at = 0; at < mix.length; at += part.length) {
				turn();
				SOFTLoopback.alcRenderSamplesSOFT(device, part, part.length / 2);
				System.arraycopy(part, 0, mix, at, Math.min(part.length, mix.length - at));
			}
			out.complete(mix);
		});
		return out.join();
	}

	private void run() {
		long device = silent ? SOFTLoopback.alcLoopbackOpenDeviceSOFT((java.nio.ByteBuffer) null) : ALC10.alcOpenDevice((java.nio.ByteBuffer) null);
		long context = device == 0 ? 0 : ALC10.alcCreateContext(device, silent ? new int[] {ALC10.ALC_FREQUENCY, RATE, SOFTLoopback.ALC_FORMAT_CHANNELS_SOFT, SOFTLoopback.ALC_STEREO_SOFT, SOFTLoopback.ALC_FORMAT_TYPE_SOFT, SOFTLoopback.ALC_FLOAT_SOFT, 0} : null);
		if (context == 0) {
			PinkValleyClient.LOG.error("No sound device could be opened, the game stays silent");
			quiet();
			return;
		}
		EXTThreadLocalContext.alcSetThreadContext(context);
		AL.setCurrentThread(AL.createCapabilities(ALC.createCapabilities(device), MemoryUtil::memCallocPointer));
		try {
			// How far away something is already counts in the gain.
			AL10.alDistanceModel(AL10.AL_NONE);
			player = AL10.alGenSources();
			AL10.alSourcei(player, AL10.AL_SOURCE_RELATIVE, 1);
			AL10.alSourcei(player, SOFTSourceSpatialize.AL_SOURCE_SPATIALIZE_SOFT, 0);
			defs.all().values().stream().filter(s -> s.lump != null).map(s -> s.lump).distinct().forEach(n -> {
				Lump l = defs.lump(n);
				if (l != null && l.bytes().length < LONG) decode(n);
			});
			while (!closed) {
				for (Runnable r; (r = work.poll()) != null;) r.run();
				if (!silent) turn();
				Thread.sleep(5);
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (RuntimeException e) {
			PinkValleyClient.LOG.error("The sound stopped", e);
			quiet();
		} finally {
			for (Voice v : voices) v.over = true;
			EXTThreadLocalContext.alcSetThreadContext(0);
			AL.setCurrentThread(null);
			ALC10.alcDestroyContext(context);
			ALC10.alcCloseDevice(device);
		}
	}

	/** Without a device every sound is over at once, so that nothing waits for it. */
	private void quiet() {
		while (!closed) {
			for (Runnable r; (r = work.poll()) != null;) r.run();
			for (Voice v : voices) v.over = true;
			voices.clear();
			try {
				Thread.sleep(20);
			} catch (InterruptedException e) {
				return;
			}
		}
	}

	private static void fill(int buffer, Audio a) {
		AL10.alBufferData(buffer, a.channels() == 1 ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16, a.samples(), a.rate());
	}

	private void turn() {
		voices.removeIf(this::done);
		stream();
	}

	private boolean done(Voice v) {
		if (v.source == 0 && !v.stop) {
			Integer b = buffers.get(v.lump);
			if (b == null) {
				CompletableFuture<Audio> f = decode(v.lump);
				if (!silent && !f.isDone()) return false;
				b = 0;
				try {
					fill(b = AL10.alGenBuffers(), f.join());
				} catch (RuntimeException e) {
					PinkValleyClient.LOG.error("The sound {} can't be played", v.lump, e);
				}
				buffers.put(v.lump, b);
				decoded.remove(v.lump);
			}
			v.source = free.isEmpty() ? AL10.alGenSources() : free.pop();
			AL10.alSourcei(v.source, AL10.AL_BUFFER, b);
			AL10.alSourcei(v.source, AL10.AL_LOOPING, v.loop ? 1 : 0);
			AL10.alSourcei(v.source, AL10.AL_SOURCE_RELATIVE, 1);
			// Sounds with two channels have a direction as well.
			AL10.alSourcei(v.source, SOFTSourceSpatialize.AL_SOURCE_SPATIALIZE_SOFT, 1);
			AL10.alSourcef(v.source, AL10.AL_MAX_GAIN, 1);
			if (v.from > 0) AL10.alSourcef(v.source, AL11.AL_SEC_OFFSET, (float) v.from);
			set(v);
			AL10.alSourcePlay(v.source);
			int error = AL10.alGetError();
			if (error != 0) PinkValleyClient.LOG.warn("OpenAL error {} for the sound {}", error, v.lump);
			return false;
		}
		boolean end = v.stop || !v.waits && AL10.alGetSourcei(v.source, AL10.AL_SOURCE_STATE) == AL10.AL_STOPPED;
		if (!end) {
			boolean wait = v.paused || hold;
			if (wait != v.waits) {
				v.waits = wait;
				if (wait) AL10.alSourcePause(v.source);
				else AL10.alSourcePlay(v.source);
			}
			set(v);
			return false;
		}
		v.over = true;
		if (v.source != 0) {
			AL10.alSourceStop(v.source);
			AL10.alSourcei(v.source, AL10.AL_BUFFER, 0);
			free.push(v.source);
		}
		return true;
	}

	private void set(Voice v) {
		AL10.alSourcef(v.source, AL10.AL_GAIN, (float) (v.gain * loud));
		AL10.alSourcef(v.source, AL10.AL_PITCH, (float) v.pitch);
		AL10.alSource3f(v.source, AL10.AL_POSITION, (float) v.right, (float) v.up, (float) v.back);
	}

	static final int RATE = 44100;
	private int queued;
	private boolean held;

	/** Keeps about a second of the song ready. */
	private void stream() {
		if (song == null) return;
		AL10.alSourcef(player, AL10.AL_GAIN, (float) Math.clamp(music * MUSIC, 0, 1));
		for (int n = AL10.alGetSourcei(player, AL10.AL_BUFFERS_PROCESSED); n > 0; n--) {
			AL10.alDeleteBuffers(AL10.alSourceUnqueueBuffers(player));
			queued--;
		}
		for (boolean again = false; queued < 10;) {
			// Ten pieces of a tenth of a second each; a sound file that isn't MP3 comes in one piece.
			List<Audio> parts = new ArrayList<>();
			int size = 0;
			for (Audio a; size < RATE / 10 && (a = song.next()) != null; size += a.samples().length / a.channels()) if (a.samples().length > 0) parts.add(a);
			if (parts.isEmpty()) {
				song.rewind();
				// An empty file on purpose is silence.
				if (again) { song = null; return; }
				again = true;
				continue;
			}
			again = false;
			Audio first = parts.getFirst();
			short[] all = new short[parts.stream().mapToInt(a -> a.samples().length).sum()];
			int at = 0;
			for (Audio a : parts) { System.arraycopy(a.samples(), 0, all, at, a.samples().length); at += a.samples().length; }
			int b = AL10.alGenBuffers();
			fill(b, new Audio(all, first.channels(), first.rate()));
			AL10.alSourceQueueBuffers(player, b);
			queued++;
		}
		if (hold != held) {
			held = hold;
			if (held) AL10.alSourcePause(player);
		}
		if (!held && AL10.alGetSourcei(player, AL10.AL_SOURCE_STATE) != AL10.AL_PLAYING) AL10.alSourcePlay(player);
	}

	@Override public void close() {
		closed = true;
		try {
			thread.join(2000);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
