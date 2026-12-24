#version 330

// The picture of another camera, seen through a mirror or a line that leads elsewhere.

uniform sampler2D Picture;

layout(std140) uniform Camera {
	mat4 ViewProj;
	vec4 Eye;
	vec4 Clip;
	vec4 Misc;
};

in vec3 place;

out vec4 fragColor;

void main() {
	if (Clip.x * place.x + Clip.y * place.z + Clip.z < 0.0) discard;
	vec2 at = gl_FragCoord.xy / Misc.yz;
#ifdef MIRROR
	at.x = 1.0 - at.x;
#endif
	fragColor = vec4(texture(Picture, at).rgb, 1.0);
}
