package pinkvalley.core;

/** The colour over the whole view: pickups, pain, poison, powers and script fades (GZDoom's v_blend.cpp). */
public final class Flash {
	private static final int[] PAIN = {0, 8, 16, 23, 30, 36, 42, 47, 53, 58, 62, 67, 71, 75, 79, 83, 87, 90, 94, 97, 100, 103, 107, 109, 112, 115, 118, 120, 123, 125,
		128, 130, 133, 135, 137, 139, 141, 143, 145, 147, 149, 151, 153, 155, 157, 159, 160, 162, 164, 165, 167, 169, 170, 172, 173, 175, 176, 178, 179, 181,
		182, 183, 185, 186, 187, 189, 190, 191, 192, 194, 195, 196, 197, 198, 200, 201, 202, 203, 204, 205, 206, 207, 209, 210, 211, 212, 213, 214, 215, 216,
		217, 218, 219, 220, 221, 221, 222, 223, 224, 225, 226, 227, 228, 229, 229, 230, 231, 232, 233, 234, 235, 235, 236, 237};

	private double r, g, b, a;

	private void add(double r, double g, double b, double a) {
		if (a <= 0) return;
		double all = this.a + (1 - this.a) * a, old = this.a / all;
		this.r = this.r * old + r * (1 - old);
		this.g = this.g * old + g * (1 - old);
		this.b = this.b * old + b * (1 - old);
		this.a = all;
	}

	private void add(int rgb, double a) { add((rgb >> 16 & 255) / 255.0, (rgb >> 8 & 255) / 255.0, (rgb & 255) / 255.0, a); }

	/** Alpha, red, green and blue in one number. */
	public static int of(PlayerInfo p) {
		Flash f = new Flash();
		Actor me = p.mo;
		double most = 0.5;
		for (Actor i = me.inv; i != null; i = i.inv) {
			int power = i.GetBlend();
			f.add(power, (power >>> 24) / 255.0);
			most = Math.max(most, (power >>> 24) / 255.0);
		}
		f.add(0xd7ba45, Math.min(p.bonuscount * 8 / 255.0, 0.5));
		Integer c = me.zclass.info("damagecolor");
		if (c != null) f.add(c, Math.min(PAIN[Math.clamp(p.damagecount, 0, 113)], 175) / 255.0);
		f.add(0.04, 0.2571, 0, Math.min(p.poisoncount, 64) / 93.2571428571);
		f.a = Math.min(f.a, most);
		f.add(p.blendR, p.blendG, p.blendB, p.blendA);
		return (int) Math.round(f.a * 255) << 24 | (int) Math.round(f.r * 255) << 16 | (int) Math.round(f.g * 255) << 8 | (int) Math.round(f.b * 255);
	}
}
