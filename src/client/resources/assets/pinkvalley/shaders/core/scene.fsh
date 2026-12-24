#version 330

// Ported from GZDoom's main.fp: software style light of ZDoom, glow, brightmaps and radial fog.

uniform sampler2D Picture;
uniform sampler2D Bright;

layout(std140) uniform Camera {
	mat4 ViewProj;
	vec4 Eye;
	vec4 Clip;
	vec4 Misc;
};

in vec3 place;
in vec2 uv;
in vec4 color;
flat in vec4 fog;
in vec2 light;
flat in int bits;
flat in vec3 glowTop;
flat in vec3 glowBottom;
in vec2 glowDist;

out vec4 fragColor;

const int SOFT = 1, WARP = 2, FOG_WALL = 4, ALPHA_ONLY = 8, COLOR_ONLY = 16, UNLIT = 32, SQUARED = 64, OPAQUE = 128, FLOOD = 256;

bool has(int bit) { return (bits & bit) != 0; }

void main() {
	if (Clip.x * place.x + Clip.y * place.z + Clip.z < 0.0) discard;
	vec2 at = uv;
	vec3 where = place;
	if (has(FLOOD)) {
		// Where the look through this gap meets the floor or ceiling it stands for.
		float along = (glowDist.x - Eye.y) / (place.y - Eye.y);
		if (!(along > 0.0)) discard;
		where = mix(Eye.xyz, place, along);
		at = vec2(where.x, -where.z) / 64.0;
	}
	if (has(WARP)) at += 0.1 * sin(6.28318530718 * (uv.yx + Misc.x * 0.125));
	vec4 texel = texture(Picture, at);
	if (has(ALPHA_ONLY)) texel = vec4(1.0, 1.0, 1.0, texel.a * dot(texel.rgb, vec3(0.3, 0.56, 0.14)));
	if (has(COLOR_ONLY)) texel.rgb = vec3(1.0);
	if (has(OPAQUE)) texel = vec4(texel.a > 0.0 ? texel.rgb : vec3(0.0), 1.0);
	else if (texel.a <= (has(SOFT) ? 0.0 : 0.499)) discard;
	float dist = distance(where, Eye.xyz);
	float clear = exp2(-light.y * (1.442692 / 64000.0) * max(16.0, dist));
	if (has(FOG_WALL)) {
		fragColor = vec4(fog.rgb, (1.0 - clear) * 0.75 * color.a);
		return;
	}
	vec3 shine = color.rgb;
	if (!has(UNLIT)) {
		float level = min(light.x + Clip.w, 1.0) * 255.0;
		float dark = 2.0 - (level + 12.0) / 128.0 - min(Eye.w / dist, 0.75);
		shine *= 1.0 - clamp(dark * 31.0, 0.0, 31.0) / 32.0;
	}
	if (glowDist.x < 1.0 && !has(FLOOD)) shine += glowTop * (1.0 - glowDist.x);
	if (glowDist.y < 1.0) shine += glowBottom * (1.0 - glowDist.y);
	shine = min(min(shine, 1.0) + texture(Bright, at).rgb, 1.0);
	vec3 result = texel.rgb * shine;
	if (fog.a > 0.0) result = mix(fog.rgb, result, clear);
#ifdef SOLID
	fragColor = vec4(result, 1.0);
#else
	fragColor = vec4(has(SQUARED) ? result * result : result, texel.a * color.a);
#endif
}
