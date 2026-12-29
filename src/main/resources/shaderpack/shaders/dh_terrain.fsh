#version 330 compatibility

#include "/lib/common.glsl"
#include "/lib/noise.glsl"
#include "/lib/light.glsl"

in vec2 lmcoord;
in vec4 tint;
in vec3 normal;
in vec3 playerPos;

/* DRAWBUFFERS:0 */
layout(location = 0) out vec4 outColor;

void main() {
    // すぐ近くは本物のブロックが描かれる
    if (length(playerPos.xz) < far * 0.4) discard;
    vec3 sun = sunDirection();
    vec3 n = normalize(normal);
    vec3 worldPos = playerPos + cameraPosition;
    vec3 albedo = varyGrass(tint.rgb, worldPos);
    // 1色で塗られた面に、ブロックの模様くらいのざらつきを足す(細かすぎる距離では消す)
    vec3 inside = worldPos - n * 0.5;
    float grain = hash(floor(inside.xz) + floor(inside.y) * 17.0);
    float fine = 1.0 - smoothstep(0.5, 1.5, length(fwidth(worldPos)));
    albedo *= 1.0 + (grain - 0.5) * 0.12 * fine;
    n = smoothSteps(n, tint.rgb, length(playerPos));
    outColor = vec4(lightSurface(albedo, n, lmcoord, 1.0, 1.0, sun), 1.0);
}
