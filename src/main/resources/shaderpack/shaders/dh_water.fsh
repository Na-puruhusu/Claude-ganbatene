#version 330 compatibility

uniform sampler2D depthtex1;

#include "/lib/common.glsl"
#include "/lib/noise.glsl"
#include "/lib/light.glsl"
#include "/lib/water.glsl"

in vec2 lmcoord;
in vec4 tint;
in vec3 normal;
in vec3 playerPos;

/* DRAWBUFFERS:0 */
layout(location = 0) out vec4 outColor;

void main() {
    // 本物のブロックがある所には重ねない
    if (texelFetch(depthtex1, ivec2(gl_FragCoord.xy), 0).r < 1.0) discard;
    if (length(playerPos.xz) < far * 0.4) discard;
    vec3 sun = sunDirection();
    vec4 result = shadeWater(tint.rgb, playerPos, normalize(normal), lmcoord, 1.0, sun);
    outColor = vec4(applyHaze(result.rgb, playerPos, sun), result.a);
}
