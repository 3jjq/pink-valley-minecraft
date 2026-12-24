package pinkvalley.loader;

import java.util.List;

/** One named texture. The picture is decoded on first use. */
public final class Texture {
	public enum Use { SPRITE, WALLPATCH, WALL, FLAT, OVERRIDE, MISC, FIRST }

	public record Patch(Texture source, int x, int y, int flip, int rotate, double alpha) {}

	public final String name;
	public final int id;
	public Use use;
	/** World units = pixels / scale. */
	public double scaleX = 1, scaleY = 1;
	public boolean worldPanning, noDecals;
	Lump lump;
	List<Patch> patches;
	private final int[] palette;
	private Image image;
	int width = -1, height;
	Integer left, top;
	/** Set for HIRES replacements, which keep the size of the texture they replace. */
	Texture sizeFrom;

	Texture(int id, String name, Use use, int[] palette) {
		this.id = id;
		this.name = name;
		this.use = use;
		this.palette = palette;
	}

	public synchronized Image image() {
		if (image != null) return image;
		if (patches == null) {
			image = Image.decode(lump.bytes(), palette, use == Use.FLAT);
			if (image == null && use == Use.FLAT) image = Image.decode(lump.bytes(), palette, false);
			if (image == null) throw new LoadException("Texture " + name + " (" + lump.path() + ") has an unknown picture format");
			if (left != null) image.left = left;
			if (top != null) image.top = top;
			return image;
		}
		Image only = patches.size() == 1 ? patches.getFirst().source.image() : null;
		boolean keepIndex = !patches.isEmpty();
		for (Patch p : patches) keepIndex &= p.source.image().index != null && p.source.lump != null && p.source.lump.archive() == GameData.IWAD;
		image = new Image(width, height, new int[width * height], keepIndex ? new byte[width * height] : null);
		for (Patch p : patches) {
			Image s = only != null ? only : p.source.image();
			boolean turned = p.rotate % 180 != 0;
			int w = turned ? s.height : s.width, h = turned ? s.width : s.height;
			for (int y = Math.max(0, -p.y); y < h && y + p.y < height; y++) {
				for (int x = Math.max(0, -p.x); x < w && x + p.x < width; x++) {
					int sx, sy;
					switch (p.rotate) {
						case 90 -> { sx = y; sy = s.height - 1 - x; }
						case 180 -> { sx = s.width - 1 - x; sy = s.height - 1 - y; }
						case 270 -> { sx = s.width - 1 - y; sy = x; }
						default -> { sx = x; sy = y; }
					}
					if ((p.flip & 1) != 0) sx = s.width - 1 - sx;
					if ((p.flip & 2) != 0) sy = s.height - 1 - sy;
					int c = s.argb[sy * s.width + sx], o = (y + p.y) * width + x + p.x;
					if (c >>> 24 == 0) continue;
					image.argb[o] = c;
					if (keepIndex) image.index[o] = s.index[sy * s.width + sx];
				}
			}
		}
		if (left != null) image.left = left;
		if (top != null) image.top = top;
		return image;
	}

	public double worldWidth() {
		return sizeFrom != null ? sizeFrom.worldWidth() : (width >= 0 ? width : image().width) / scaleX;
	}

	public double worldHeight() {
		return sizeFrom != null ? sizeFrom.worldHeight() : (width >= 0 ? height : image().height) / scaleY;
	}

	/** Pixels per world unit, including the HIRES rule. */
	public double texelsX() { return image().width / worldWidth(); }
	public double texelsY() { return image().height / worldHeight(); }

	@Override
	public String toString() { return name + "(" + use + ")"; }
}
