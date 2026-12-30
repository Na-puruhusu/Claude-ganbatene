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
in float foliage;

/* DRAWBUFFERS:0 */
layout(location = 0) out vec4 outColor;

void main() {
    vec4 color = texture(gtexture, texcoord);
    if (color.a < alphaTestRef) discard;
    vec3 sun = sunDirection();
    vec3 n = normalize(normal);
    vec3 base = color.rgb * tint.rgb;
    vec3 albedo = varyGrass(base, playerPos + cameraPosition);
    n = smoothSteps(n, base, length(playerPos));
    float shadow = shadowAt(playerPos, n);
    vec3 lit = lightSurface(albedo, n, lmcoord, tint.a, shadow, sun);
    if (foliage > 0.5) {
        float back = pow(max(dot(normalize(playerPos), sun), 0.0), 4.0);
        lit += albedo * vec3(1.0, 0.92, 0.55) * back * shadow * dayAmount(sun) * (1.0 - rainStrength) * 0.55;
    }
    outColor = vec4(lit, color.a);
}
