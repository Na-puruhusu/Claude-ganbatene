#version 330 compatibility

uniform sampler2D gtexture;
uniform float alphaTestRef;

#include "/lib/common.glsl"
#include "/lib/noise.glsl"
#include "/lib/light.glsl"
#include "/lib/shadow.glsl"
#include "/lib/water.glsl"

in vec2 texcoord;
in vec2 lmcoord;
in vec4 tint;
in vec3 normal;
in vec3 playerPos;
flat in int isWater;

/* DRAWBUFFERS:0 */
layout(location = 0) out vec4 outColor;

void main() {
    vec4 color = texture(gtexture, texcoord);
    if (color.a < alphaTestRef) discard;
    vec3 sun = sunDirection();
    vec3 n = normalize(normal);
    float shadow = shadowAt(playerPos, n);
    vec4 result;
    if (isWater == 1) {
        result = shadeWater(tint.rgb, playerPos, n, lmcoord, shadow, sun);
    } else {
        result = vec4(lightSurface(color.rgb * tint.rgb, n, lmcoord, tint.a, shadow, sun), color.a);
    }
    outColor = vec4(applyHaze(result.rgb, playerPos, sun), result.a);
}
