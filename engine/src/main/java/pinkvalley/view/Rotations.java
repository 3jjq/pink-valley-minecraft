package pinkvalley.view;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import pinkvalley.loader.Texture;
import pinkvalley.loader.Textures;

/** Which picture shows a sprite frame from which of 16 directions. Ported from GZDoom's r_data/sprites.cpp. */
public final class Rotations {
	public static final class Frame {
		public final Texture[] texture = new Texture[16];
		public int flip;
		boolean turns;
		boolean same() { return texture[0] == texture[1]; }
	}

	/** Four letters of the sprite and the letter of the frame. */
	private final Map<String, Frame> frames = new HashMap<>();

	public Rotations(Textures t) {
		// The last picture of a name wins.
		for (Texture x : List.copyOf(t.all).reversed()) {
			String n = x.name;
			if (x.use != Texture.Use.SPRITE || n.length() < 6) continue;
			if (add(n.substring(0, 4) + n.charAt(4), n.charAt(5), false, x) && n.length() == 8) add(n.substring(0, 4) + n.charAt(6), n.charAt(7), true, x);
		}
		for (Frame f : frames.values()) {
			if (!f.turns) {
				for (int i = 1; i < 16; i++) f.texture[i] = f.texture[0];
				if ((f.flip & 1) != 0) f.flip = 0xffff;
			} else for (int i = 0; i < 16; i++) if (f.texture[i] == null && f.texture[i ^ 1] != null) {
				f.texture[i] = f.texture[i ^ 1];
				if ((f.flip & 1 << (i ^ 1)) != 0) f.flip |= 1 << i;
			}
		}
	}

	private boolean add(String key, char c, boolean flipped, Texture x) {
		int r = c >= '0' && c <= '9' ? c - '0' : c >= 'A' && c <= 'G' ? c - 'A' + 10 : 17;
		if (r > 16) return false;
		Frame f = frames.computeIfAbsent(key, k -> new Frame());
		if (r == 0) {
			for (int i = 14; i >= 0; i -= 2) if (f.texture[i] == null) {
				f.texture[i] = x;
				if (flipped) f.flip |= 1 << i;
				f.turns = false;
			}
			return true;
		}
		r = r <= 8 ? (r - 1) * 2 : (r - 9) * 2 + 1;
		if (f.texture[r] == null) {
			f.texture[r] = x;
			if (flipped) f.flip |= 1 << r;
			f.turns = true;
		}
		return true;
	}

	public Frame get(String sprite, int frame) { return frames.get(sprite + (char) ('A' + frame)); }

	/** Direction 0 to 15 for the angle between the line of sight and the way the actor faces. */
	static int direction(Frame f, double angle, boolean flipped) {
		double a = (flipped ? -angle : angle) + 101.25 - (f.same() ? 0 : 11.25);
		return (int) Math.floor((a % 360 + 360) % 360 / 22.5) & 15;
	}
}
