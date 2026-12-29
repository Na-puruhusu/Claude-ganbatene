// 地面の明るさ(線形の色で計算して、最後に画面用に戻す)
// 草の色かどうか(0〜1)
float grassiness(vec3 color) {
    return smoothstep(0.01, 0.07, color.g - max(color.r * 0.92, color.b));
}

// 草地の色むら。近くと遠くで同じ式を使い、境目が出ないようにする
vec3 varyGrass(vec3 color, vec3 worldPos) {
    float green = grassiness(color);
    if (green <= 0.0) return color;
    float wide = valueNoise(worldPos.xz / 97.0);
    float mid = valueNoise(worldPos.xz / 23.0 + 41.3);
    float dry = smoothstep(0.36, 0.70, wide * 0.65 + mid * 0.35);
    float shade = 0.90 + 0.20 * valueNoise(worldPos.xz / 9.0 + 7.1);
    // 実際の草原は鮮やかな緑より、くすんだ緑から枯れ草色が多い
    float luma = dot(color, vec3(0.3, 0.6, 0.1));
    vec3 muted = mix(color, luma * vec3(1.10, 1.02, 0.72), 0.25);
    vec3 straw = luma * vec3(1.55, 1.24, 0.66);
    return mix(color, mix(muted, straw, dry * 0.75) * shade, green);
}

// 遠くの段差の側面は、地面に近い向きとして照らす。縞模様を抑え、斜面の明暗は少し残す
vec3 smoothSteps(vec3 normal, vec3 color, float dist) {
    if (abs(normal.y) > 0.5) return normal;
    float amount = smoothstep(10.0, 80.0, dist) * 0.88 * grassiness(color);
    return normalize(mix(normal, vec3(0.0, 1.0, 0.0), amount));
}

vec3 lightSurface(vec3 albedo, vec3 normal, vec2 lm, float ao, float shadow, vec3 sun) {
    vec3 light = sun.y > -0.04 ? sun : -sun;
    float sky = clamp((lm.y - 1.0 / 32.0) * 16.0 / 15.0, 0.0, 1.0);
    float block = clamp((lm.x - 1.0 / 32.0) * 16.0 / 15.0, 0.0, 1.0);
    float day = dayAmount(sun);

    vec3 sunColor = mix(vec3(1.10, 0.56, 0.26), vec3(1.08, 0.99, 0.86), smoothstep(0.05, 0.45, sun.y));
    vec3 direct = mix(vec3(0.05, 0.07, 0.12), sunColor, day) * (1.0 - 0.85 * rainStrength);
    direct *= smoothstep(0.0, 0.10, abs(light.y));
    direct *= max(dot(normal, light), 0.0) * shadow * smoothstep(0.55, 0.93, sky);

    vec3 ambient = mix(vec3(0.030, 0.040, 0.075), vec3(0.33, 0.41, 0.56), day);
    ambient *= sky * sky * (0.78 + 0.22 * normal.y);

    vec3 lamp = vec3(1.25, 0.76, 0.40) * block * block * block;

    vec3 linear = pow(albedo, vec3(2.2)) * (direct + ambient + lamp + 0.010) * pow(ao, 1.7);
    linear /= 1.0 + max(linear - 0.75, 0.0);
    return pow(linear, vec3(1.0 / 2.2));
}
