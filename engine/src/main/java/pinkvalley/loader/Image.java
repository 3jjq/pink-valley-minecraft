package pinkvalley.loader;

/**
 * Pixels exactly as stored. Paletted pictures keep their indices, because translations work on those.
 * {@code argb} is always filled; {@code index} is null for true colour pictures.
 */
public final class Image {
	public final int width, height;
	public int left, top;
	public final int[] argb;
	public final byte[] index;

	public Image(int width, int height, int[] argb, byte[] index) {
		this.width = width;
		this.height = height;
		this.argb = argb;
		this.index = index;
	}

	public static Image blank(int w, int h) {
		return new Image(w, h, new int[w * h], null);
	}

	/** Decodes a PNG, a Doom patch or a raw flat. Returns null if the data is none of these. */
	public static Image decode(byte[] d, int[] palette, boolean flat) {
		if (Png.is(d)) return Png.decode(d);
		if (flat) {
			int size = d.length == 4096 || d.length == 4160 || d.length == 8192 ? 64 : d.length == 16384 ? 128 : d.length == 65536 ? 256 : 0;
			if (size == 0) return null;
			byte[] idx = new byte[size * size];
			int[] px = new int[size * size];
			for (int i = 0; i < px.length; i++) px[i] = palette[(idx[i] = d[i]) & 255];
			return new Image(size, size, px, idx);
		}
		return patch(d, palette);
	}

	private static Image patch(byte[] d, int[] palette) {
		if (d.length < 13) return null;
		var b = Wad.le(d);
		int w = b.getShort(0), h = b.getShort(2);
		if (w <= 0 || h <= 0 || w > 4096 || h > 4096 || d.length < 8 + 4 * w) return null;
		int[] px = new int[w * h];
		byte[] idx = new byte[w * h];
		for (int x = 0; x < w; x++) {
			int o = b.getInt(8 + 4 * x), base = -1;
			if (o < 0 || o >= d.length) return null;
			while (o < d.length && (d[o] & 255) != 255) {
				if (o + 3 >= d.length) return null;
				int delta = d[o] & 255, n = d[o + 1] & 255;
				// Tall patches store offsets relative to the previous post.
				base = delta <= base ? base + delta : delta;
				for (int i = 0; i < n && o + 3 + i < d.length; i++) {
					int y = base + i;
					if (y >= 0 && y < h) px[y * w + x] = palette[(idx[y * w + x] = d[o + 3 + i]) & 255];
				}
				o += n + 4;
			}
		}
		Image r = new Image(w, h, px, idx);
		r.left = b.getShort(4);
		r.top = b.getShort(6);
		return r;
	}

	public static int[] palette(byte[] playpal) {
		int[] p = new int[256];
		for (int i = 0; i < 256; i++) p[i] = 0xff000000 | (playpal[3 * i] & 255) << 16 | (playpal[3 * i + 1] & 255) << 8 | playpal[3 * i + 2] & 255;
		return p;
	}
}
