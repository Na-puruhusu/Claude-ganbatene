#version 330 compatibility

uniform sampler2D gtexture;
uniform float alphaTestRef;

#include "/lib/common.glsl"
#include "/lib/noise.glsl"
#include "/lib/light.glsl"
#include "/lib/shadow.glsl"

in vec2 texcoord;
in vec2 lmcoord;
in vec4 tint;
in vec3 normal;
in vec3 playerPos;

/* DRAWBUFFERS:0 */
layout(location = 0) out vec4 outColor;

void main() {
    vec4 color = texture(gtexture, texcoord);
    if (color.a < alphaTestRef) discard;
    vec3 sun = sunDirection();
    vec3 n = normalize(normal);
    vec3 albedo = varyGrass(color.rgb * tint.rgb, playerPos + cameraPosition, n);
    outColor = vec4(lightSurface(albedo, n, lmcoord, tint.a, shadowAt(playerPos, n), sun), color.a);
}
