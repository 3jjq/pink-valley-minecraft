package pinkvalley.loader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** The IWAD with the PK3 on top. Later lumps win, as in GZDoom. */
public final class GameData implements AutoCloseable {
	public static final int IWAD = 0, PK3 = 1;

	public final List<Lump> lumps = new ArrayList<>();
	private final Map<String, List<Lump>> byName = new HashMap<>();
	private final Map<String, Lump> byPath = new HashMap<>();
	private ZipFile zip;

	public GameData(Path iwad, Path pk3) {
		try {
			try {
				addWad(new Wad(Files.readAllBytes(iwad)));
			} catch (LoadException e) {
				throw new LoadException(iwad + " is damaged or not a WAD file. Please copy it again.", e);
			}
			zip = new ZipFile(pk3.toFile(), java.nio.charset.StandardCharsets.ISO_8859_1);
			addZip();
		} catch (IOException e) {
			close();
			throw new LoadException((zip == null && !lumps.isEmpty() ? pk3 : iwad) + " can't be read. Please copy it again.", e);
		}
		if (find("PLAYPAL") == null) throw new LoadException(iwad.getFileName() + " has no PLAYPAL lump, so it is not a Doom IWAD");
		if (byPath.get("zmapinfo") == null || byPath.get("maps/a_new_day.wad") == null) throw new LoadException(pk3.getFileName() + " is not The Pink Valley");
	}

	private void addWad(Wad wad) {
		Lump.Ns ns = Lump.Ns.GLOBAL;
		for (Wad.Entry e : wad.entries) {
			switch (e.name()) {
				case "S_START", "SS_START" -> { ns = Lump.Ns.SPRITES; continue; }
				case "F_START", "FF_START" -> { ns = Lump.Ns.FLATS; continue; }
				case "P_START", "PP_START" -> { ns = Lump.Ns.PATCHES; continue; }
				case "TX_START" -> { ns = Lump.Ns.TEXTURES; continue; }
				case "S_END", "SS_END", "F_END", "FF_END", "P_END", "PP_END", "TX_END" -> { ns = Lump.Ns.GLOBAL; continue; }
				default -> { }
			}
			if (e.size() == 0) continue;
			add(new Lump(IWAD, lumps.size(), e.name(), e.name(), ns, () -> wad.read(e)));
		}
	}

	private void addZip() {
		List<ZipEntry> files = new ArrayList<>(Collections.list(zip.entries()));
		files.removeIf(ZipEntry::isDirectory);
		files.sort(Comparator.comparing(f -> f.getName().toLowerCase(Locale.ROOT)));
		for (ZipEntry f : files) {
			String path = f.getName().toLowerCase(Locale.ROOT);
			int slash = path.indexOf('/');
			Lump.Ns ns = slash < 0 ? Lump.Ns.GLOBAL : switch (path.substring(0, slash)) {
				case "sprites" -> Lump.Ns.SPRITES;
				case "flats" -> Lump.Ns.FLATS;
				case "patches" -> Lump.Ns.PATCHES;
				case "textures" -> Lump.Ns.TEXTURES;
				case "hires" -> Lump.Ns.HIRES;
				case "graphics" -> Lump.Ns.GRAPHICS;
				case "sounds" -> Lump.Ns.SOUNDS;
				case "music" -> Lump.Ns.MUSIC;
				case "maps" -> Lump.Ns.MAPS;
				case "acs" -> Lump.Ns.ACS;
				default -> Lump.Ns.HIDDEN;
			};
			String base = path.substring(path.lastIndexOf('/') + 1);
			int dot = base.lastIndexOf('.');
			if (dot >= 0) base = base.substring(0, dot);
			if (ns != Lump.Ns.MAPS && base.length() > 8) base = base.substring(0, 8);
			base = base.toUpperCase(Locale.ROOT).replace('^', '\\');
			add(new Lump(PK3, lumps.size(), path, base, ns, () -> {
				try (var in = zip.getInputStream(f)) {
					return in.readAllBytes();
				} catch (IOException e) {
					throw new LoadException("Could not read " + f.getName() + " from the PK3", e);
				}
			}));
		}
	}

	private void add(Lump l) {
		lumps.add(l);
		byName.computeIfAbsent(l.name(), k -> new ArrayList<>()).add(l);
		if (l.archive() == PK3) byPath.put(l.path(), l);
	}

	public List<Lump> all(String name) {
		return byName.getOrDefault(name.toUpperCase(Locale.ROOT), List.of());
	}

	/** Last lump with this short name in one of the namespaces, or null. */
	public Lump find(String name, Lump.Ns... ns) {
		List<Lump> l = all(name);
		for (int i = l.size() - 1; i >= 0; i--) {
			if (ns.length == 0 && l.get(i).ns() == Lump.Ns.GLOBAL) return l.get(i);
			for (Lump.Ns n : ns) if (l.get(i).ns() == n) return l.get(i);
		}
		return null;
	}

	public Lump path(String path) {
		return byPath.get(path.toLowerCase(Locale.ROOT).replace('\\', '/'));
	}

	@Override
	public void close() {
		try {
			if (zip != null) zip.close();
		} catch (IOException ignored) {
			// Read-only archive: nothing can be lost.
		}
	}
}
