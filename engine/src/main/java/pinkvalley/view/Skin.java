package pinkvalley.view;

import pinkvalley.loader.Texture;

/** Everything triangles must share to be drawn together. "texture" null = plain colour, "clamp" bits: 1 = sideways, 2 = up and down. */
public record Skin(Texture texture, int translation, Style style, int clamp) {
	public enum Style {
		/** Walls and floors, seen from one side. */
		SOLID,
		/** The same, a bit closer to the camera, so it wins against a surface at the same place. */
		NEAR,
		/** Sprites and models, seen from both sides. */
		THING, THING_NEAR,
		/** Drawn after everything solid, from far to near. */
		CLEAR, ADD, SUBTRACT, MULTIPLY,
		/** Marks on walls. */
		DECAL, DECAL_ADD,
		/** Hides what is behind the sky without painting anything. */
		SKY;

		public boolean sorted() { return ordinal() >= CLEAR.ordinal() && ordinal() <= MULTIPLY.ordinal(); }
	}
}
