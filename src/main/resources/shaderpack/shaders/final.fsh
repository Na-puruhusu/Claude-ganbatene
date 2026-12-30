#version 330 compatibility

uniform sampler2D colortex0;
const bool colortex0MipmapEnabled = true;

in vec2 texcoord;

layout(location = 0) out vec4 outColor;

void main() {
    vec3 color = texture(colortex0, texcoord).rgb;

    // 明るい所のにじみ
    vec3 glow = vec3(0.0);
    for (int level = 3; level <= 6; level++) {
        vec3 c = textureLod(colortex0, texcoord, float(level)).rgb;
        glow += max(c - 0.78, 0.0);
    }
    color += glow * 0.16;

    // 仕上げ: 明暗の差を少し強め、影は青く、日なたは暖かく
    vec3 curve = color * color * (3.0 - 2.0 * color);
    color = mix(color, clamp(curve, 0.0, 1.0), 0.28);
    float luma = dot(color, vec3(0.2126, 0.7152, 0.0722));
    color *= mix(vec3(0.95, 0.98, 1.06), vec3(1.04, 1.01, 0.96), smoothstep(0.15, 0.75, luma));
    color = mix(vec3(luma), color, 1.04);

    // 暗い所の色の段差を目立たなくする
    color += (fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5) / 255.0;
    outColor = vec4(color, 1.0);
}
