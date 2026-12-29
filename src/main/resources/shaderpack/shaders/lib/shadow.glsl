uniform sampler2DShadow shadowtex0;
uniform mat4 shadowModelView;
uniform mat4 shadowProjection;

#include "/lib/distort.glsl"

float shadowAt(vec3 playerPos, vec3 normal) {
    float dist = length(playerPos);
    float fade = smoothstep(96.0, 120.0, dist);
    if (fade >= 1.0) return 1.0;
    vec3 pos = playerPos + normal * (0.06 + dist * 0.004);
    vec4 clip = shadowProjection * (shadowModelView * vec4(pos, 1.0));
    vec3 uv = distortShadow(clip.xyz / clip.w) * 0.5 + 0.5;
    float texel = 1.0 / 2048.0;
    float lit = 0.0;
    lit += texture(shadowtex0, vec3(uv.xy + vec2( 0.6,  0.6) * texel, uv.z - 0.0002));
    lit += texture(shadowtex0, vec3(uv.xy + vec2(-0.6,  0.6) * texel, uv.z - 0.0002));
    lit += texture(shadowtex0, vec3(uv.xy + vec2( 0.6, -0.6) * texel, uv.z - 0.0002));
    lit += texture(shadowtex0, vec3(uv.xy + vec2(-0.6, -0.6) * texel, uv.z - 0.0002));
    return mix(lit * 0.25, 1.0, fade);
}
