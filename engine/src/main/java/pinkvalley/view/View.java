package pinkvalley.view;

import pinkvalley.core.Line;

/**
 * A camera. Angles in degrees, "extraLight" 0 to 255 is the flash of a shot.
 * "clip" is a mirror or portal line: only what lies on its front side is seen. "camera" is the actor that is not drawn, or null.
 */
public record View(double x, double y, double z, double yaw, double pitch, double roll, double fov, Line clip, Object camera, int extraLight, int depth) {
	public View at(double x, double y, double z, double yaw, Line clip) {
		return new View(x, y, z, yaw, pitch, roll, fov, clip, null, extraLight, depth + 1);
	}
}
