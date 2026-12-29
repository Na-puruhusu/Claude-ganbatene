// 影の地図は近くほど細かくする
vec3 distortShadow(vec3 p) {
    float factor = length(p.xy) * 0.85 + 0.15;
    return vec3(p.xy / factor, p.z * 0.2);
}
