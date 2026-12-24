package pinkvalley.loader;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Wavefront model as triangles: x, y, z, u, v, nx, ny, nz per corner. */
public final class Obj {
	public static final int STRIDE = 8;
	public final float[] corners;

	public Obj(Lump l) {
		List<double[]> v = new ArrayList<>(), t = new ArrayList<>(), n = new ArrayList<>();
		float[] out = new float[4096];
		int at = 0;
		for (String line : l.text().split("\n")) {
			String[] p = line.trim().split("\\s+");
			switch (p[0]) {
				case "v" -> v.add(nums(p));
				case "vt" -> t.add(nums(p));
				case "vn" -> n.add(nums(p));
				case "f" -> {
					// Fans, as GZDoom splits polygons.
					for (int i = 2; i + 1 < p.length; i++) for (int c : new int[] {1, i, i + 1}) {
						String[] q = p[c].split("/");
						double[] a = v.get(index(q[0], v.size()));
						double[] b = q.length > 1 && !q[1].isEmpty() ? t.get(index(q[1], t.size())) : new double[2];
						double[] d = q.length > 2 ? n.get(index(q[2], n.size())) : new double[3];
						if (at + STRIDE > out.length) out = Arrays.copyOf(out, out.length * 2);
						for (int k = 0; k < 3; k++) out[at++] = (float) a[k];
						out[at++] = (float) b[0];
						out[at++] = (float) b[1];
						for (int k = 0; k < 3; k++) out[at++] = (float) d[k];
					}
				}
				default -> { }
			}
		}
		corners = Arrays.copyOf(out, at);
		if (at == 0) throw new LoadException("Model " + l.path() + " has no faces");
	}

	private static int index(String s, int size) {
		int i = Integer.parseInt(s);
		return i < 0 ? size + i : i - 1;
	}

	private static double[] nums(String[] p) {
		double[] r = new double[p.length - 1];
		for (int i = 0; i < r.length; i++) r[i] = Double.parseDouble(p[i + 1]);
		return r;
	}
}
