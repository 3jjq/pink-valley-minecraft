package pinkvalley.view;

import java.util.HashMap;
import java.util.Map;
import pinkvalley.loader.Image;
import pinkvalley.loader.Texture;

/** The dome behind everything, around the camera. Ported from GZDoom's hw_skydome.cpp. */
public final class Sky {
	private static final int COLUMNS = 128, ROWS = 4;
	private static final double SIZE = 10000, OFFSET = 57;
	private static final Map<Texture, Sky> ALL = new HashMap<>();

	/** Plain colors above and below, drawn first. */
	public final Mesh caps = new Mesh();
	public final Mesh dome = new Mesh();
	public final Skin skin;

	public static Sky of(Texture t) { return ALL.computeIfAbsent(t, Sky::new); }

	private double move, stretch, repeatX, repeatY;

	private Sky(Texture t) {
		skin = new Skin(t, 0, Skin.Style.SKY, 0);
		double w = t.worldWidth(), h = t.worldHeight();
		repeatX = w < 1024 ? Math.floor(1024 / w) : 1;
		repeatY = 1;
		if (h < 128) {
			move = -1250;
			stretch = 128 / 230.0;
			repeatY = Math.floor(128 / h);
		} else if (h < 200) {
			move = -1250;
			stretch = h / 230;
		} else if (h <= 240) {
			move = (200 - h) * OFFSET;
			stretch = 1 + (h - 200) / 200 * 1.17;
		} else {
			move = -40 * OFFSET;
			stretch = 1.2 * 1.17;
			repeatY = 240 / h;
		}
		for (int lower = 0; lower < 2; lower++) {
			Image i = t.image();
			int rows = Math.min(30, i.height), from = lower == 0 ? 0 : (i.height - rows) * i.width;
			long r = 0, g = 0, b = 0;
			for (int k = 0; k < rows * i.width; k++) {
				int c = i.argb[from + k];
				r += c >> 16 & 255;
				g += c >> 8 & 255;
				b += c & 255;
			}
			int n = rows * i.width, color = 0xff000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
			for (int c = 1; c + 1 < COLUMNS; c++) face(caps, null, color, lower == 1, new int[] {1, 1, 1}, new int[] {0, c, c + 1});
			for (int row = 0; row < ROWS; row++) for (int c = 0; c < COLUMNS; c++) {
				face(dome, skin, -1, lower == 1, new int[] {row, row, row + 1}, new int[] {c, c + 1, c + 1});
				face(dome, skin, -1, lower == 1, new int[] {row, row + 1, row + 1}, new int[] {c, c + 1, c});
			}
		}
	}

	private void face(Mesh m, Skin s, int color, boolean lower, int[] row, int[] column) {
		Face f = new Face(s, 3);
		f.bits = Face.UNLIT;
		f.color = color;
		for (int i = 0; i < 3; i++) {
			double top = Math.toRadians(360.0 * column[i] / COLUMNS), side = Math.toRadians(60.0 * (ROWS - row[i]) / ROWS), z = SIZE * Math.sin(side) * (lower ? -1 : 1);
			if (row[i] != ROWS) z += 300;
			double v = lower ? 1 + (double) (ROWS - row[i]) / ROWS : (double) row[i] / ROWS;
			f.with(Math.cos(top) * SIZE * Math.cos(side), -Math.sin(top) * SIZE * Math.cos(side), (z - 1) * stretch + move, repeatX * (1 - (double) column[i] / COLUMNS), repeatY * v);
		}
		int first = m.size;
		f.into(m);
		// The topmost ring fades into the plain color.
		if (s != null && !lower) for (int i = 0; i < 3; i++) if (row[i] == 0) m.data[(first + i) * Mesh.INTS + 5] &= 0xffffff;
	}
}
