package pinkvalley.view;

import java.util.Arrays;

/** Corners of triangles as the graphics card gets them. Floats are stored as their bits. */
public final class Mesh {
	/** x, height, y, u v, colour, fog colour, light, fog strength, glow from above and below with their distances. */
	public static final int INTS = 13, BYTES = 4 * INTS;

	public int[] data = new int[INTS * 256];
	/** Number of corners. */
	public int size;
	/** Changes with the content, so the client knows when to send it again. */
	public int version;

	int[] room() {
		if ((size + 1) * INTS > data.length) data = Arrays.copyOf(data, data.length * 2);
		return data;
	}

	void append(int[] more) {
		if (size * INTS + more.length > data.length) data = Arrays.copyOf(data, Math.max(2 * data.length, size * INTS + more.length));
		System.arraycopy(more, 0, data, size * INTS, more.length);
		size += more.length / INTS;
	}

	void clear() {
		size = 0;
		version++;
	}

	/** Makes triangles vanish without moving the others. */
	void erase(int first, int count) {
		Arrays.fill(data, first * INTS, (first + count) * INTS, 0);
		version++;
	}
}
