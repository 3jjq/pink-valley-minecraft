package pinkvalley.script;

import java.util.TreeMap;

/** Named random streams, all from one seed. The same seed and input give the same game. */
public final class Rng {
	private static TreeMap<String, Rng> streams = new TreeMap<>();
	private static long seed = 1;
	private long s;

	private Rng(String name) {
		s = mix(seed * 0x9E3779B97F4A7C15L + name.hashCode());
	}

	public static void seed(long v) {
		seed = v;
		streams = new TreeMap<>();
	}

	public static Rng get(String name) {
		Rng r = streams.get(name);
		if (r == null) streams.put(name, r = new Rng(name));
		return r;
	}

	private static long mix(long z) {
		z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
		z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
		return z ^ z >>> 31;
	}

	public int bits() { return (int) (mix(s += 0x9E3779B97F4A7C15L) >>> 32); }
	/** 0 to 255. */
	public int next() { return bits() & 255; }
	public int below(int n) { return n <= 0 ? 0 : Integer.remainderUnsigned(bits(), n); }
	public double real() { return Integer.toUnsignedLong(bits()) / 4294967296.0; }
	public int random2() { return next() - next(); }

	public static int random(String rng, int a, int b) {
		if (a > b) { int t = a; a = b; b = t; }
		Rng r = get(rng);
		return b - a == -1 ? r.bits() : a + r.below(b - a + 1);
	}

	public static double frandom(String rng, double a, double b) { return a + get(rng).real() * (b - a); }
	public static int random2(String rng, int mask) { Rng r = get(rng); return (r.bits() & mask) - (r.bits() & mask); }
	public static int pick(String rng, int n) { return get(rng).below(n); }

	public static TreeMap<String, Long> save() {
		TreeMap<String, Long> m = new TreeMap<>();
		streams.forEach((k, v) -> m.put(k, v.s));
		m.put("", seed);
		return m;
	}

	public static void load(TreeMap<String, Long> m) {
		seed(m.get(""));
		m.forEach((k, v) -> { if (!k.isEmpty()) get(k).s = v; });
	}
}
