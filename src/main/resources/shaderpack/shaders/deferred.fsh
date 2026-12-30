#version 330 compatibility

const int shadowMapResolution = 2048;
const float shadowDistance = 160.0;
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

const float CLOUD_BOTTOM = 520.0;
const float CLOUD_TOP = 700.0;

// 雲の濃さ。下は平らで、上はもこもこと丸く盛り上がる
float cloudDensity(vec3 p) {
    float h = (p.y - CLOUD_BOTTOM) / (CLOUD_TOP - CLOUD_BOTTOM);
    if (h <= 0.0 || h >= 1.0) return 0.0;
    vec2 q = (p.xz + vec2(frameTimeCounter * 4.0, 0.0)) / 430.0;
    float base = cloudShape(q);
    float puff = valueNoise(q * 9.0 + h * 3.1) * 0.65 + valueNoise(q * 23.0 - h * 7.3) * 0.35;
    float shape = base - mix(0.54, 0.36, rainStrength) - h * h * 0.22 + (puff - 0.5) * 0.17;
    return clamp(shape * 7.0, 0.0, 1.0) * smoothstep(0.0, 0.10, h);
}

vec3 clouds(vec3 color, vec3 dir, vec3 sun) {
    if (dir.y <= 0.015 || cameraPosition.y >= CLOUD_BOTTOM) return color;
    float day = dayAmount(sun);
    float enter = (CLOUD_BOTTOM - cameraPosition.y) / dir.y;
    float leave = (CLOUD_TOP - cameraPosition.y) / dir.y;
    float stride = min((leave - enter) / 32.0, 60.0);
    float jitter = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    float passed = 1.0;
    vec3 sum = vec3(0.0);
    vec3 lit = mix(vec3(0.10, 0.12, 0.18), vec3(1.06, 1.02, 0.96), day);
    vec3 dim = mix(vec3(0.035, 0.045, 0.08), vec3(0.54, 0.62, 0.76), day);
    for (int i = 0; i < 32; i++) {
        vec3 p = cameraPosition + dir * (enter + stride * (float(i) + 0.2 + 0.6 * jitter));
        float d = cloudDensity(p);
        if (d <= 0.0) continue;
        float blocked = cloudDensity(p + sun * 28.0) + cloudDensity(p + sun * 75.0);
        vec3 c = mix(dim, lit, exp(-blocked * 1.3)) * (1.0 - 0.45 * rainStrength);
        float a = 1.0 - exp(-d * stride * 0.035);
        sum += c * a * passed;
        passed *= 1.0 - a;
        if (passed < 0.03) break;
    }
    float fade = exp(-enter / 6000.0);
    return color * mix(1.0, passed, fade) + sum * fade;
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

    if (dir.y > 0.02) {
        vec2 p = dir.xz / dir.y * vec2(0.9, 2.6) + vec2(frameTimeCounter * 0.002, 0.0);
        float wisp = smoothstep(0.52, 0.90, cloudShape(p * 1.3));
        color = mix(color, mix(vec3(0.12, 0.14, 0.2), vec3(0.95, 0.97, 1.0), day), wisp * 0.35 * smoothstep(0.02, 0.2, dir.y));
    }
    return clouds(color, dir, sun);
}

float contactShade(float depth) {
    vec4 v = gbufferProjectionInverse * vec4(vec3(texcoord, depth) * 2.0 - 1.0, 1.0);
    vec3 center = v.xyz / v.w;
    float dist = length(center);
    if (dist > 80.0) return 1.0;
    vec3 n = normalize(cross(dFdx(center), dFdy(center)));
    mat4 projection = inverse(gbufferProjectionInverse);
    float spin = 6.2832 * fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    float radius = 0.7;
    float blocked = 0.0;
    for (int i = 0; i < 10; i++) {
        float r = radius * (float(i) + 0.5) / 10.0;
        float a = spin + float(i) * 2.4;
        vec3 probe = center + vec3(cos(a) * r, sin(a) * r, 0.0) + n * r * 0.6;
        vec4 clip = projection * vec4(probe, 1.0);
        vec2 uv = clip.xy / clip.w * 0.5 + 0.5;
        float other = texture(depthtex0, uv).r;
        vec4 o = gbufferProjectionInverse * vec4(vec3(uv, other) * 2.0 - 1.0, 1.0);
        vec3 offset = o.xyz / o.w - center;
        float len = length(offset);
        blocked += max(dot(n, offset / max(len, 0.001)) - 0.15, 0.0) * smoothstep(radius * 2.0, radius * 0.5, len);
    }
    return 1.0 - clamp(blocked * 0.13, 0.0, 0.55) * (1.0 - smoothstep(48.0, 80.0, dist));
}

void main() {
    vec3 color = texture(colortex0, texcoord).rgb;
    float depth = texture(depthtex0, texcoord).r;
    vec3 sun = sunDirection();

    if (depth < 1.0) {
        // 手に持った物は遠くにないのでそのまま
        if (depth > 0.56) color = applyHaze(color * contactShade(depth), toPlayer(gbufferProjectionInverse, depth), sun);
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
