// 太陽・空・かすみの共通部分
uniform mat4 gbufferModelViewInverse;
uniform vec3 sunPosition;
uniform vec3 cameraPosition;
uniform float rainStrength;
uniform float far;
uniform int isEyeInWater;
uniform ivec2 eyeBrightnessSmooth;
#ifdef DISTANT_HORIZONS
uniform int dhRenderDistance;
#endif

vec3 sunDirection() {
    return normalize(mat3(gbufferModelViewInverse) * sunPosition);
}

float dayAmount(vec3 sun) {
    return smoothstep(-0.08, 0.22, sun.y);
}

// 空の色(画面にそのまま出す明るさ)
vec3 skyGradient(vec3 dir, vec3 sun) {
    float up = clamp(dir.y, 0.0, 1.0);
    float horizon = pow(1.0 - up, 3.0);
    vec3 day = mix(vec3(0.27, 0.47, 0.78), vec3(0.69, 0.79, 0.89), horizon);
    vec3 night = mix(vec3(0.015, 0.022, 0.05), vec3(0.06, 0.08, 0.13), horizon);
    vec3 color = mix(night, day, dayAmount(sun));

    float toward = max(dot(dir, sun), 0.0);
    float low = 1.0 - smoothstep(0.05, 0.40, abs(sun.y));
    color = mix(color, vec3(0.98, 0.58, 0.30), low * horizon * (0.25 + 0.60 * pow(toward, 4.0)));
    color += vec3(1.0, 0.88, 0.66) * pow(toward, 24.0) * 0.16 * dayAmount(sun);

    float grey = dot(color, vec3(0.3, 0.6, 0.1));
    return mix(color, vec3(grey * 0.85 + 0.02), rainStrength * 0.85);
}

// 距離に応じて空の色に近づける(遠くの山が青くかすむ)
vec3 applyHaze(vec3 color, vec3 playerPos, vec3 sun) {
    float dist = length(playerPos);
    vec3 dir = playerPos / max(dist, 0.001);

    if (isEyeInWater == 1) {
        vec3 water = vec3(0.04, 0.17, 0.25) * (0.25 + 0.75 * dayAmount(sun));
        return mix(color, water, 1.0 - exp(-dist * 0.045));
    }
    if (isEyeInWater == 2) return mix(color, vec3(0.75, 0.22, 0.02), 1.0 - exp(-dist * 0.9));

    float outside = clamp(float(eyeBrightnessSmooth.y) / 180.0, 0.0, 1.0);
    float height = cameraPosition.y + playerPos.y * 0.5;
    float density = 0.00042 * exp(-max(height - 90.0, 0.0) / 220.0) * (1.0 + 3.0 * rainStrength);
    float amount = 1.0 - exp(-max(dist - 48.0, 0.0) * density);

    float flatDist = length(playerPos.xz);
#ifdef DISTANT_HORIZONS
    float edge = max(float(dhRenderDistance), far);
#else
    float edge = far;
#endif
    amount = max(amount, smoothstep(edge * 0.80, edge * 0.98, flatDist));

    vec3 haze = skyGradient(normalize(vec3(dir.x, max(dir.y, 0.0) * 0.5 + 0.02, dir.z)), sun);
    haze = mix(haze * vec3(0.86, 0.94, 1.04), haze, smoothstep(0.55, 1.0, amount));
    return mix(color, haze, amount * outside);
}
