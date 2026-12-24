package pinkvalley.loader;

import java.io.ByteArrayInputStream;
import java.util.Arrays;
import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.JavaLayerException;
import javazoom.jl.decoder.SampleBuffer;

/** Decoded sound: interleaved 16 bit samples. */
public record Audio(short[] samples, int channels, int rate) {
	/** Ogg needs a library the engine doesn't have, so the client supplies it. */
	public interface OggDecoder { Audio decode(byte[] d); }

	public static boolean isOgg(byte[] d) { return d.length > 4 && d[0] == 'O' && d[1] == 'g' && d[2] == 'g'; }
	public static boolean isMidi(byte[] d) { return d.length > 4 && (d[0] == 'M' && d[1] == 'T' && d[2] == 'h' || d[0] == 'M' && d[1] == 'U' && d[2] == 'S' && d[3] == 26); }

	public double seconds() { return (double) samples.length / channels / rate; }

	public static Audio decode(byte[] d, OggDecoder ogg) {
		if (isOgg(d)) return ogg.decode(d);
		if (d.length > 12 && d[0] == 'R' && d[1] == 'I' && d[2] == 'F') return wav(d);
		if (d.length > 8 && d[0] == 3 && d[1] == 0 && d[3] < 0x7f && (d[0] & 255) != 0xff) return dmx(d);
		return mp3(d);
	}

	/** Doom's own format: 8 bit, with 16 padding samples on both ends. */
	private static Audio dmx(byte[] d) {
		var b = Wad.le(d);
		int rate = b.getShort(2) & 0xffff, n = Math.min(b.getInt(4), d.length - 8), s = 8;
		if (n > 32) { s += 16; n -= 32; }
		short[] o = new short[Math.max(0, n)];
		for (int i = 0; i < o.length; i++) o[i] = (short) ((d[s + i] & 255) - 128 << 8);
		return new Audio(o, 1, rate);
	}

	/** A long song piece by piece, so that it can start before all of it is decoded. */
	public static final class Song {
		private final byte[] data;
		private final Audio whole;
		private Bitstream in;
		private Decoder decoder;

		public Song(byte[] d, OggDecoder ogg) {
			data = d;
			// Only the many MP3 songs are long.
			whole = isOgg(d) || d[0] == 'R' || d[0] == 3 ? decode(d, ogg) : null;
			rewind();
		}

		public void rewind() {
			in = new Bitstream(new ByteArrayInputStream(data));
			decoder = new Decoder();
		}

		/** Null at the end. */
		public Audio next() {
			if (whole != null) {
				if (in == null) return null;
				in = null;
				return whole;
			}
			try {
				Header h = in.readFrame();
				if (h == null) return null;
				SampleBuffer b = (SampleBuffer) decoder.decodeFrame(h, in);
				in.closeFrame();
				return new Audio(Arrays.copyOf(b.getBuffer(), b.getBufferLength()), b.getChannelCount(), b.getSampleFrequency());
			} catch (JavaLayerException | ArrayIndexOutOfBoundsException e) {
				// What comes after a damaged spot is lost, as at the end of the file.
				return null;
			}
		}
	}

	private static Audio mp3(byte[] d) {
		short[] out = new short[1 << 16];
		int n = 0, ch = 0, rate = 0;
		Song song = new Song(d, null);
		for (Audio a; (a = song.next()) != null;) {
			if (ch == 0) { ch = a.channels; rate = a.rate; }
			int len = a.samples.length;
			if (n + len > out.length) out = Arrays.copyOf(out, Math.max(out.length * 2, n + len));
			System.arraycopy(a.samples, 0, out, n, len);
			n += len;
		}
		if (n == 0) throw new LoadException("Unknown sound format");
		return new Audio(Arrays.copyOf(out, n), ch, rate);
	}

	private static Audio wav(byte[] d) {
		var b = Wad.le(d);
		int fmt = 0, ch = 0, rate = 0, align = 0, bits = 0, per = 0;
		int[] c1 = null, c2 = null;
		for (int o = 12; o + 8 <= d.length;) {
			int id = b.getInt(o), len = b.getInt(o + 4), s = o + 8;
			if (len < 0 || (long) s + len > d.length) len = d.length - s;
			if (id == 0x20746d66) {
				fmt = b.getShort(s) & 0xffff;
				ch = b.getShort(s + 2);
				rate = b.getInt(s + 4);
				align = b.getShort(s + 12) & 0xffff;
				bits = b.getShort(s + 14);
				if (fmt == 2) {
					per = b.getShort(s + 18) & 0xffff;
					int n = b.getShort(s + 20);
					c1 = new int[n];
					c2 = new int[n];
					for (int i = 0; i < n; i++) { c1[i] = b.getShort(s + 22 + 4 * i); c2[i] = b.getShort(s + 24 + 4 * i); }
				}
			} else if (id == 0x61746164) {
				if (fmt == 2) return new Audio(adpcm(d, s, len, ch, align, per, c1, c2), ch, rate);
				int w = bits / 8, n = len / w;
				short[] out = new short[n];
				for (int i = 0; i < n; i++) {
					int q = s + i * w;
					out[i] = switch (fmt << 8 | bits) {
						case 1 << 8 | 8 -> (short) ((d[q] & 255) - 128 << 8);
						case 1 << 8 | 16 -> b.getShort(q);
						case 1 << 8 | 24 -> (short) (d[q + 1] & 255 | d[q + 2] << 8);
						case 3 << 8 | 32 -> (short) Math.clamp(Math.round(b.getFloat(q) * 32767), -32768, 32767);
						default -> throw new LoadException("Unknown WAV format " + fmt + "/" + bits);
					};
				}
				return new Audio(out, ch, rate);
			}
			o = s + len + (len & 1);
		}
		throw new LoadException("WAV without data");
	}

	private static final int[] ADAPT = {230, 230, 230, 230, 307, 409, 512, 614, 768, 614, 512, 409, 307, 230, 230, 230};

	private static short[] adpcm(byte[] d, int s, int len, int ch, int align, int per, int[] c1, int[] c2) {
		var b = Wad.le(d);
		int blocks = (len + align - 1) / align, at = 0;
		short[] out = new short[blocks * per * ch];
		int[] pred = new int[ch], delta = new int[ch], s1 = new int[ch], s2 = new int[ch];
		for (int k = 0; k < blocks; k++) {
			int o = s + k * align, end = Math.min(o + align, s + len);
			if (end - o < 7 * ch) break;
			for (int c = 0; c < ch; c++) {
				pred[c] = Math.min(d[o + c] & 255, c1.length - 1);
				delta[c] = b.getShort(o + ch + 2 * c);
				s1[c] = b.getShort(o + 3 * ch + 2 * c);
				s2[c] = b.getShort(o + 5 * ch + 2 * c);
			}
			for (int c = 0; c < ch; c++) out[at++] = (short) s2[c];
			for (int c = 0; c < ch; c++) out[at++] = (short) s1[c];
			int c = 0;
			for (int q = o + 7 * ch; q < end; q++) for (int half = 0; half < 2; half++) {
				int nib = half == 0 ? d[q] >> 4 & 15 : d[q] & 15, sg = nib >= 8 ? nib - 16 : nib;
				int v = Math.clamp((s1[c] * c1[pred[c]] + s2[c] * c2[pred[c]] >> 8) + sg * delta[c], -32768, 32767);
				s2[c] = s1[c];
				s1[c] = v;
				delta[c] = Math.max(16, ADAPT[nib] * delta[c] >> 8);
				if (at < out.length) out[at++] = (short) v;
				c = (c + 1) % ch;
			}
		}
		return Arrays.copyOf(out, at);
	}
}
