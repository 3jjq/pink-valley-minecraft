package pinkvalley.loader;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/** Small PNG reader. ImageIO applies gamma to grey pictures and drops Doom's grAb offsets, so it can't be used here. */
public final class Png {
	private Png() {}

	public static boolean is(byte[] d) {
		return d.length > 33 && d[0] == (byte) 0x89 && d[1] == 'P' && d[2] == 'N' && d[3] == 'G';
	}

	public static Image decode(byte[] d) {
		ByteBuffer b = ByteBuffer.wrap(d);
		int w = b.getInt(16), h = b.getInt(20), bits = d[24], type = d[25];
		boolean interlaced = d[28] != 0;
		if (w <= 0 || h <= 0 || (long) w * h > 1 << 26) throw new LoadException("Bad PNG size " + w + "x" + h);
		int left = 0, top = 0;
		int[] pal = null;
		byte[] trns = null;
		Inflater inf = new Inflater();
		int channels = switch (type) { case 0, 3 -> 1; case 2 -> 3; case 4 -> 2; case 6 -> 4; default -> throw new LoadException("Bad PNG colour type " + type); };
		int bpp = Math.max(1, channels * bits / 8);
		int[][] passes = interlaced ? new int[][] {{0, 0, 8, 8}, {4, 0, 8, 8}, {0, 4, 4, 8}, {2, 0, 4, 4}, {0, 2, 2, 4}, {1, 0, 2, 2}, {0, 1, 1, 2}} : new int[][] {{0, 0, 1, 1}};
		int total = 0;
		for (int[] p : passes) {
			int pw = (w - p[0] + p[2] - 1) / p[2], ph = (h - p[1] + p[3] - 1) / p[3];
			if (pw > 0 && ph > 0) total += ph * (1 + (pw * channels * bits + 7) / 8);
		}
		byte[] raw = new byte[total];
		int got = 0;
		try {
			for (int o = 8; o + 12 <= d.length;) {
				int len = b.getInt(o), id = b.getInt(o + 4), s = o + 8;
				if (len < 0 || (long) s + len > d.length) len = d.length - s;
				if (id == 0x67724162 && len >= 8) { // grAb
					left = b.getInt(s);
					top = b.getInt(s + 4);
				} else if (id == 0x504c5445) { // PLTE
					pal = new int[256];
					Arrays.fill(pal, 0xff000000);
					for (int i = 0; i < len / 3; i++) pal[i] = 0xff000000 | (d[s + 3 * i] & 255) << 16 | (d[s + 3 * i + 1] & 255) << 8 | d[s + 3 * i + 2] & 255;
				} else if (id == 0x74524e53) { // tRNS
					trns = Arrays.copyOfRange(d, s, s + len);
				} else if (id == 0x49444154) { // IDAT
					inf.setInput(d, s, len);
					int n;
					while (got < total && (n = inf.inflate(raw, got, total - got)) > 0) got += n;
				} else if (id == 0x49454e44) break; // IEND
				o = s + len + 4;
			}
		} catch (DataFormatException e) {
			throw new LoadException("Damaged PNG", e);
		} finally {
			inf.end();
		}
		int[] px = new int[w * h];
		byte[] idx = type == 3 ? new byte[w * h] : null;
		if (type == 3 && pal == null) throw new LoadException("Paletted PNG without palette");
		int at = 0;
		for (int[] p : passes) {
			int pw = (w - p[0] + p[2] - 1) / p[2], ph = (h - p[1] + p[3] - 1) / p[3];
			if (pw <= 0 || ph <= 0) continue;
			int row = (pw * channels * bits + 7) / 8;
			for (int y = 0; y < ph; y++) {
				int f = raw[at], line = at + 1, up = y == 0 ? -1 : line - row - 1;
				for (int i = 0; i < row; i++) {
					int a = i >= bpp ? raw[line + i - bpp] & 255 : 0, u = up < 0 ? 0 : raw[up + i] & 255, c = i >= bpp && up >= 0 ? raw[up + i - bpp] & 255 : 0;
					raw[line + i] += (byte) switch (f) {
						case 1 -> a;
						case 2 -> u;
						case 3 -> (a + u) / 2;
						case 4 -> {
							int q = a + u - c, da = Math.abs(q - a), du = Math.abs(q - u), dc = Math.abs(q - c);
							yield da <= du && da <= dc ? a : du <= dc ? u : c;
						}
						default -> 0;
					};
				}
				for (int x = 0; x < pw; x++) {
					int out = (p[1] + y * p[3]) * w + p[0] + x * p[2];
					if (bits < 8 || channels == 1 && bits == 8) {
						int v = bits == 8 ? raw[line + x] & 255 : raw[line + x * bits / 8] >> 8 - bits - x * bits % 8 & (1 << bits) - 1;
						if (type == 3) {
							idx[out] = (byte) v;
							px[out] = trns != null && v < trns.length ? pal[v] & 0xffffff | (trns[v] & 255) << 24 : pal[v];
						} else {
							int g = v * 255 / ((1 << bits) - 1);
							boolean clear = trns != null && trns.length >= 2 && ((trns[0] & 255) << 8 | trns[1] & 255) == v;
							px[out] = (clear ? 0 : 0xff000000) | g * 0x10101;
						}
						continue;
					}
					int st = bits / 8, q = line + x * channels * st, r = raw[q] & 255;
					int g = channels >= 3 ? raw[q + st] & 255 : r, bl = channels >= 3 ? raw[q + 2 * st] & 255 : r;
					int al = channels == 4 ? raw[q + 3 * st] & 255 : channels == 2 ? raw[q + st] & 255 : 255;
					if (type == 2 && trns != null && trns.length >= 6 && bits == 8 && (trns[1] & 255) == r && (trns[3] & 255) == g && (trns[5] & 255) == bl) al = 0;
					px[out] = al << 24 | r << 16 | g << 8 | bl;
				}
				at += row + 1;
			}
		}
		Image r = new Image(w, h, px, idx);
		r.left = left;
		r.top = top;
		return r;
	}
}
