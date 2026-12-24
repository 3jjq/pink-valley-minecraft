#version 330

in vec3 Position;
in vec2 UV;
in vec4 Color;
in vec4 Fog;
in vec2 Light;
in vec4 GlowTop;
in vec4 GlowBottom;
in vec2 GlowDist;

layout(std140) uniform Camera {
	mat4 ViewProj;
	// Position of the eye, brightness near the eye.
	vec4 Eye;
	// Line of a mirror: only points with a positive distance show. Last: light of a shot.
	vec4 Clip;
	// Seconds, width, height, how much nearer things win against walls.
	vec4 Misc;
};

out vec3 place;
out vec2 uv;
out vec4 color;
flat out vec4 fog;
out vec2 light;
flat out int bits;
flat out vec3 glowTop;
flat out vec3 glowBottom;
out vec2 glowDist;

void main() {
	gl_Position = ViewProj * vec4(Position, 1.0);
#ifdef NEAR
	gl_Position.z += Misc.w * gl_Position.w;
#endif
	// The filling of a gap lies behind a fence in the same place.
	if ((int(Light.x * 0.5) & 256) != 0) gl_Position.z -= Misc.w * gl_Position.w;
	place = Position;
	uv = UV;
	color = Color;
	fog = Fog;
	bits = int(Light.x * 0.5);
	light = vec2(Light.x - 2.0 * float(bits), Light.y);
	glowTop = GlowTop.rgb;
	glowBottom = GlowBottom.rgb;
	glowDist = GlowDist;
}
