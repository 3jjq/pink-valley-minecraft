package pinkvalley.loader;

/** One file inside the IWAD or the PK3. {@code name} is the 8 character upper case short name Doom looks up. */
public record Lump(int archive, int order, String path, String name, Ns ns, Source source) {
	public enum Ns { GLOBAL, SPRITES, FLATS, PATCHES, TEXTURES, HIRES, GRAPHICS, SOUNDS, MUSIC, MAPS, ACS, HIDDEN }

	public interface Source { byte[] read(); }

	public byte[] bytes() {
		return source.read();
	}

	public String text() {
		return new String(source.read(), java.nio.charset.StandardCharsets.ISO_8859_1).replace("\r", "");
	}
}
