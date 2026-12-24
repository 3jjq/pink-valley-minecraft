package pinkvalley.loader;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class Wad {
	public record Entry(String name, int pos, int size) {}

	public final byte[] data;
	public final List<Entry> entries = new ArrayList<>();

	public Wad(byte[] data) {
		this.data = data;
		ByteBuffer b = le(data);
		if (data.length < 12 || data[1] != 'W' || data[2] != 'A' || data[3] != 'D') throw new LoadException("Not a WAD file");
		int n = b.getInt(4), dir = b.getInt(8);
		if (n < 0 || dir < 0 || dir + 16L * n > data.length) throw new LoadException("Damaged WAD directory");
		for (int i = 0; i < n; i++) {
			int o = dir + 16 * i, pos = b.getInt(o), size = b.getInt(o + 4);
			if (size < 0 || size > 0 && (pos < 0 || (long) pos + size > data.length)) throw new LoadException("Damaged WAD entry " + i);
			entries.add(new Entry(name8(data, o + 8), pos, size));
		}
	}

	public byte[] read(Entry e) {
		return Arrays.copyOfRange(data, e.pos, e.pos + e.size);
	}

	/** Returns null when the lump is missing. */
	public byte[] find(String name) {
		for (Entry e : entries) if (e.name.equals(name)) return read(e);
		return null;
	}

	public static ByteBuffer le(byte[] d) {
		return ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN);
	}

	public static String name8(byte[] d, int o) {
		int n = 0;
		while (n < 8 && d[o + n] != 0) n++;
		return new String(d, o, n, StandardCharsets.ISO_8859_1).toUpperCase(Locale.ROOT);
	}
}
