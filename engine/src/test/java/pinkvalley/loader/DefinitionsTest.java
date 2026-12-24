package pinkvalley.loader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import pinkvalley.Original;

class DefinitionsTest {
	@Test
	void mapInfo() {
		MapInfo m = new MapInfo(Original.data().find("ZMAPINFO"));
		assertEquals("A_NEW_DAY", m.firstMap);
		assertEquals(6, m.skills.size());
		assertEquals("thewayaheadfeelslonely", m.maps.get("__").next);
		assertEquals("melancolia", m.maps.get("__").secretNext);
		// The story must be one unbroken chain.
		String at = m.firstMap.toLowerCase();
		int n = 0;
		for (; at != null; at = m.maps.get(at).next, n++) {
			assertNotNull(m.maps.get(at), at);
			assertNotNull(Original.data().path("maps/" + at + ".wad"), at);
		}
		assertEquals(18, n);
	}

	@Test
	void textDefinitionsAndModels() {
		Defs d = new Defs(Original.data(), Original.textures());
		System.out.println("models " + d.modelList.size() + " animations " + d.animations.size() + " brightmaps " + d.brightmaps.size() + " decals " + d.decals.size() + " translations " + d.translations.keySet() + "\nmissing in the original: " + d.missing);
		List<String> bad = new ArrayList<>();
		for (Defs.Model m : d.modelList) {
			Lump mesh = Original.data().path(m.mesh), skin = Original.data().path(m.skin);
			if (mesh == null) bad.add(m.actor + " mesh " + m.mesh);
			else new Obj(mesh);
			if (skin == null) bad.add(m.actor + " skin " + m.skin);
			else assertEquals(skin, Original.textures().find(m.skin, null).lump, m.skin);
			if (skin != null) assertNotNull(Image.decode(skin.bytes(), Original.textures().palette, false), m.skin);
		}
		assertEquals(List.of(), bad);
	}

	@Test
	void everySoundDecodes() throws Exception {
		GameData data = Original.data();
		String base = new String(getClass().getResourceAsStream("/gzdoom/sndinfo.txt").readAllBytes(), StandardCharsets.ISO_8859_1);
		SoundDefs defs = new SoundDefs(data, base, data.find("SNDINFO").text());
		List<String> noLump = Collections.synchronizedList(new ArrayList<>()), bad = Collections.synchronizedList(new ArrayList<>());
		for (Map.Entry<String, SoundDefs.Sound> e : defs.all().entrySet()) if (e.getValue().lump != null && defs.lump(e.getValue().lump) == null) noLump.add(e.getKey() + "=" + e.getValue().lump);
		double[] total = new double[1];
		int[] ogg = new int[1], midi = new int[1];
		data.lumps.parallelStream().filter(l -> l.ns() == Lump.Ns.SOUNDS || l.ns() == Lump.Ns.MUSIC || l.archive() == GameData.IWAD && l.name().startsWith("DS")).forEach(l -> {
			try {
				byte[] b = l.bytes();
				if (Audio.isMidi(b)) { synchronized (midi) { midi[0]++; } return; }
				Audio a = Audio.decode(b, o -> { synchronized (ogg) { ogg[0]++; } return new Audio(new short[2], 1, 44100); });
				synchronized (total) { total[0] += a.seconds(); }
				// NOMUSIC is an empty file on purpose: the scripts play it for silence.
				if (a.samples().length == 0 && !l.name().equals("NOMUSIC") || a.rate() < 4000) bad.add(l.path() + " empty");
			} catch (RuntimeException e) {
				bad.add(l.path() + " " + e);
			}
		});
		System.out.printf("%.0f minutes of sound, %d ogg for the client test, %d midi%n", total[0] / 60, ogg[0], midi[0]);
		System.out.println("sound names without a lump: " + noLump.stream().sorted().toList());
		assertEquals(List.of(), bad);
	}
}
