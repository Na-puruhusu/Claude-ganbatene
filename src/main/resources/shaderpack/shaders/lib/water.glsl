uniform float frameTimeCounter;

vec3 waterNormal(vec3 worldPos, float dist) {
    vec2 p = worldPos.xz;
    float t = frameTimeCounter;
    vec2 a = p * 0.45 + vec2(t * 0.55, t * 0.30);
    vec2 b = p * 1.30 - vec2(t * 0.40, t * 0.65);
    float e = 0.35;
    float h  = valueNoise(a) + 0.45 * valueNoise(b);
    float hx = valueNoise(a + vec2(e, 0.0)) + 0.45 * valueNoise(b + vec2(e, 0.0));
    float hz = valueNoise(a + vec2(0.0, e)) + 0.45 * valueNoise(b + vec2(0.0, e));
    float strength = 0.16 * (1.0 - smoothstep(24.0, 220.0, dist)) + 0.025;
    return normalize(vec3(-(hx - h) * strength / e, 1.0, -(hz - h) * strength / e));
}

vec4 shadeWater(vec3 tint, vec3 playerPos, vec3 normal, vec2 lm, float shadow, vec3 sun) {
    vec3 view = normalize(playerPos);
    vec3 n = normal.y > 0.5 ? waterNormal(playerPos + cameraPosition, length(playerPos)) : normal;
    float sky = clamp((lm.y - 1.0 / 32.0) * 16.0 / 15.0, 0.0, 1.0);
    float facing = clamp(dot(-view, n), 0.0, 1.0);
    float fresnel = 0.03 + 0.97 * pow(1.0 - facing, 5.0);

    vec3 ray = reflect(view, n);
    ray.y = abs(ray.y);
    vec3 mirrored = skyGradient(ray, sun) * (0.15 + 0.85 * sky);
    vec3 body = lightSurface(mix(vec3(0.07, 0.25, 0.30), tint * 0.6, 0.35), vec3(0.0, 1.0, 0.0), lm, 1.0, shadow, sun);

    vec3 color = mix(body, mirrored, clamp(fresnel * 1.15, 0.0, 1.0));
    vec3 light = sun.y > -0.04 ? sun : -sun;
    float glint = pow(max(dot(ray, light), 0.0), 320.0) * shadow * sky * (1.0 - rainStrength);
    color += vec3(1.0, 0.92, 0.75) * glint * (0.25 + 0.75 * dayAmount(sun));
    return vec4(color, clamp(mix(0.68, 0.97, fresnel) + glint, 0.0, 1.0));
}
