package pinkvalley.client.render;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.lwjgl.system.MemoryUtil;
import pinkvalley.core.Translations;
import pinkvalley.loader.Defs;
import pinkvalley.loader.Image;
import pinkvalley.loader.Texture;
import pinkvalley.view.Looks;

/** The original's pictures on the graphics card, pixel for pixel. */
final class Pictures implements AutoCloseable {
	private record Key(Texture texture, int translation) {}

	private final Looks looks;
	private final Map<Key, GpuTextureView> all = new HashMap<>();
	private final Map<Integer, byte[]> maps = new HashMap<>();
	private final GpuTextureView white = send("white", 1, 1, new int[] {-1}), black = send("black", 1, 1, new int[] {0xff000000});

	Pictures(Looks looks) { this.looks = looks; }

	GpuTextureView black() { return black; }

	GpuTextureView get(Texture t, int translation) {
		if (t == null) return white;
		return all.computeIfAbsent(new Key(t, translation), k -> {
			Image i = t.image();
			int[] px = i.argb;
			if (translation != 0 && i.index != null) {
				byte[] map = maps.computeIfAbsent(translation, this::map);
				px = px.clone();
				for (int j = 0; j < px.length; j++) if (px[j] >>> 24 != 0) px[j] = looks.textures.palette[map[i.index[j] & 255] & 255];
			}
			return send(t.name, i.width, i.height, px);
		});
	}

	GpuTextureView bright(Texture t) {
		Texture b = t == null || t.use != Texture.Use.SPRITE ? null : looks.defs.brightmaps.get(t.name);
		if (b == null) return black;
		return all.computeIfAbsent(new Key(b, -1), k -> send(b.name, b.image().width, b.image().height, b.image().argb));
	}

	private byte[] map(int translation) {
		String text = Translations.text(translation);
		byte[] named = looks.defs.translations.get(text.toLowerCase(Locale.ROOT));
		if (named != null) return named;
		byte[] m = new byte[256];
		for (int i = 0; i < 256; i++) m[i] = (byte) i;
		if (text.contains("=")) for (String part : text.replace("\"", "").split(",")) Defs.range(m, part);
		return m;
	}

	private static GpuTextureView send(String name, int width, int height, int[] argb) {
		var device = RenderSystem.getDevice();
		GpuTexture t = device.createTexture("Pink Valley " + name, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, width, height, 1, 1);
		ByteBuffer b = MemoryUtil.memAlloc(4 * width * height);
		try {
			for (int i = 0; i < argb.length; i++) {
				int c = argb[i];
				b.putInt(4 * i, c & 0xff00ff00 | c >> 16 & 255 | (c & 255) << 16);
			}
			device.createCommandEncoder().writeToTexture(t, b, 0, 0, 0, 0, width, height);
		} finally {
			MemoryUtil.memFree(b);
		}
		return device.createTextureView(t);
	}

	@Override public void close() {
		for (GpuTextureView v : all.values()) close(v);
		close(white);
		close(black);
	}

	private static void close(GpuTextureView v) {
		v.close();
		v.texture().close();
	}
}
