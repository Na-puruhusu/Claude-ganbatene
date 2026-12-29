#version 330 compatibility

const int shadowMapResolution = 2048;
const float shadowDistance = 128.0;
const float shadowDistanceRenderMul = 1.0;
const bool shadowHardwareFiltering = true;
const float sunPathRotation = -35.0;

uniform sampler2D colortex0;
uniform sampler2D depthtex0;
uniform mat4 gbufferProjectionInverse;
uniform float frameTimeCounter;
#ifdef DISTANT_HORIZONS
uniform sampler2D dhDepthTex0;
uniform mat4 dhProjectionInverse;
#endif

#include "/lib/common.glsl"
#include "/lib/noise.glsl"

in vec2 texcoord;

/* DRAWBUFFERS:0 */
layout(location = 0) out vec4 outColor;

vec3 toPlayer(mat4 projectionInverse, float depth) {
    vec4 view = projectionInverse * vec4(vec3(texcoord, depth) * 2.0 - 1.0, 1.0);
    return (gbufferModelViewInverse * vec4(view.xyz / view.w, 1.0)).xyz;
}

float cloudShape(vec2 p) {
    float sum = 0.0;
    float amp = 0.5;
    for (int i = 0; i < 5; i++) {
        sum += valueNoise(p) * amp;
        p = mat2(1.6, 1.2, -1.2, 1.6) * p + 11.7;
        amp *= 0.5;
    }
    return sum;
}

vec3 drawSky(vec3 dir, vec3 sun) {
    vec3 color = skyGradient(dir, sun);
    float day = dayAmount(sun);
    float clear = 1.0 - rainStrength;

    float toSun = dot(dir, sun);
    color += vec3(1.0, 0.93, 0.80) * smoothstep(0.99955, 0.99980, toSun) * clear;
    color += vec3(0.75, 0.80, 0.88) * smoothstep(0.99970, 0.99985, -toSun) * clear * (1.0 - day);
    if (dir.y > 0.0) {
        vec2 cell = floor(dir.xz / (dir.y + 0.35) * 260.0);
        color += vec3(step(0.9975, hash(cell))) * (1.0 - day) * clear * smoothstep(0.02, 0.2, dir.y) * 0.6;
    }

    // 雲は高さ 520 にある薄い層
    float above = 520.0 - cameraPosition.y;
    if (dir.y > 0.004 && above > 0.0) {
        float t = above / dir.y;
        vec2 p = (cameraPosition.xz + dir.xz * t + vec2(frameTimeCounter * 4.0, 0.0)) / 520.0;
        float shape = cloudShape(p);
        float cover = smoothstep(mix(0.50, 0.30, rainStrength), mix(0.78, 0.62, rainStrength), shape);
        if (cover > 0.0) {
            vec2 toward = normalize(sun.xz + vec2(0.0001)) * 0.22;
            float thick = clamp((cloudShape(p + toward) - shape) * 3.0 + 0.45, 0.0, 1.0);
            vec3 bright = mix(vec3(0.10, 0.12, 0.18), vec3(1.0, 0.98, 0.95), day);
            vec3 dark = mix(vec3(0.04, 0.05, 0.09), vec3(0.66, 0.72, 0.82), day);
            vec3 cloud = mix(bright, dark, thick) * (1.0 - 0.45 * rainStrength);
            color = mix(color, cloud, cover * 0.92 * exp(-t / 7000.0));
        }
    }
    return color;
}

void main() {
    vec3 color = texture(colortex0, texcoord).rgb;
    float depth = texture(depthtex0, texcoord).r;
    vec3 sun = sunDirection();

    if (depth < 1.0) {
        // 手に持った物は遠くにないのでそのまま
        if (depth > 0.56) color = applyHaze(color, toPlayer(gbufferProjectionInverse, depth), sun);
    } else {
#ifdef DISTANT_HORIZONS
        float farDepth = texture(dhDepthTex0, texcoord).r;
        if (farDepth < 1.0) {
            outColor = vec4(applyHaze(color, toPlayer(dhProjectionInverse, farDepth), sun), 1.0);
            return;
        }
#endif
        vec3 dir = normalize(toPlayer(gbufferProjectionInverse, 1.0));
        if (isEyeInWater == 0) color = drawSky(dir, sun);
        else color = applyHaze(color, dir * 400.0, sun);
    }
    outColor = vec4(color, 1.0);
}
