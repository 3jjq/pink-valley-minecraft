package pinkvalley.view;

import java.util.Arrays;
import pinkvalley.core.Plane;

/** A convex polygon with its light. Corners run counter-clockwise when seen from the visible side. */
final class Face {
	/** Extra bits for the shader, stored with the light. */
	static final int SOFT = 1, WARP = 2, FOG_WALL = 4, ALPHA_ONLY = 8, COLOR_ONLY = 16, UNLIT = 32, SQUARED = 64;
	/** OPAQUE: holes in the picture are black. FLOOD: a gap that shows the floor or ceiling at the height "flood". */
	static final int OPAQUE = 128, FLOOD = 256;
	/** x y z u v per corner. */
	static final int STEP = 5;

	Skin skin;
	double[] c;
	int n;
	int bits;
	/** 0xAARRGGBB. */
	int color = -1;
	/** 0xRRGGBB, used when "density" is not 0. */
	int fog;
	double light = 1, density, flood;
	Plane glowTop, glowBottom;
	int topColor, bottomColor;
	double topHeight, bottomHeight;
	/** Finished triangles of a see-through model, drawn instead of the corners. */
	int[] ready;

	Face(Skin skin, int corners) {
		this.skin = skin;
		c = new double[corners * STEP];
	}

	Face with(double x, double y, double z, double u, double v) {
		int i = n++ * STEP;
		c[i] = x;
		c[i + 1] = y;
		c[i + 2] = z;
		c[i + 3] = u;
		c[i + 4] = v;
		return this;
	}

	/** Only a place for sorting. */
	void with3(double x, double y, double z) {
		c = new double[] {x, y, z, 0, 0};
		n = 1;
	}

	private Face like(int corners) {
		Face f = new Face(skin, corners);
		f.bits = bits;
		f.color = color;
		f.fog = fog;
		f.light = light;
		f.density = density;
		f.flood = flood;
		f.glowTop = glowTop;
		f.glowBottom = glowBottom;
		f.topColor = topColor;
		f.bottomColor = bottomColor;
		f.topHeight = topHeight;
		f.bottomHeight = bottomHeight;
		return f;
	}

	/** The part above or below a floor or ceiling, or null. */
	Face cut(Plane p, boolean above) {
		Face f = like(n + 1);
		for (int i = 0; i < n; i++) {
			int a = i * STEP, b = (i + 1) % n * STEP;
			double da = c[a + 2] - p.z(c[a], c[a + 1]), db = c[b + 2] - p.z(c[b], c[b + 1]);
			if (!above) {
				da = -da;
				db = -db;
			}
			if (da >= 0) f.with(c[a], c[a + 1], c[a + 2], c[a + 3], c[a + 4]);
			if (da > 0 && db < 0 || da < 0 && db > 0) {
				double t = da / (da - db);
				if (f.n * STEP == f.c.length) f.c = Arrays.copyOf(f.c, f.c.length + STEP);
				f.with(c[a] + t * (c[b] - c[a]), c[a + 1] + t * (c[b + 1] - c[a + 1]), c[a + 2] + t * (c[b + 2] - c[a + 2]), c[a + 3] + t * (c[b + 3] - c[a + 3]), c[a + 4] + t * (c[b + 4] - c[a + 4]));
			}
		}
		return f.n < 3 ? null : f;
	}

	/** Red and blue swapped, because the card reads the bytes in the order R G B A. */
	private static int bytes(int argb) { return argb & 0xff00ff00 | argb >> 16 & 255 | (argb & 255) << 16; }

	private void corner(Mesh m, int i) {
		int[] d = m.room();
		int o = m.size++ * Mesh.INTS;
		i *= STEP;
		// Height comes second on the graphics card.
		for (int k = 0; k < STEP; k++) d[o + (k == 1 ? 2 : k == 2 ? 1 : k)] = Float.floatToRawIntBits((float) c[i + k]);
		d[o + 5] = bytes(color);
		d[o + 6] = bytes(density == 0 || fog == 0 ? 0 : 0xff000000 | fog);
		// The light is below 2, so the bits can sit above it.
		d[o + 7] = Float.floatToRawIntBits((float) (Math.clamp(light, 0, 1) + 2 * bits));
		d[o + 8] = Float.floatToRawIntBits((float) density);
		d[o + 9] = bytes(topColor);
		d[o + 10] = bytes(bottomColor);
		d[o + 11] = Float.floatToRawIntBits((bits & FLOOD) != 0 ? (float) flood : topHeight <= 0 ? 1 : (float) ((glowTop.z(c[i], c[i + 1]) - c[i + 2]) / topHeight));
		d[o + 12] = Float.floatToRawIntBits(bottomHeight <= 0 ? 1 : (float) ((c[i + 2] - glowBottom.z(c[i], c[i + 1])) / bottomHeight));
	}

	void into(Mesh m) {
		if (ready != null) {
			m.append(ready);
			return;
		}
		for (int i = 2; i < n; i++) {
			corner(m, 0);
			corner(m, i - 1);
			corner(m, i);
		}
	}

	int corners() { return ready != null ? ready.length / Mesh.INTS : 3 * (n - 2); }
}
