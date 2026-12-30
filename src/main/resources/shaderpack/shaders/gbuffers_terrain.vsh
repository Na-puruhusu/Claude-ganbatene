#version 330 compatibility

uniform mat4 gbufferModelViewInverse;
uniform vec3 cameraPosition;
uniform float frameTimeCounter;
uniform float rainStrength;

in vec4 mc_midTexCoord;

out vec2 texcoord;
out vec2 lmcoord;
out vec4 tint;
out vec3 normal;
out vec3 playerPos;
out float foliage;

void main() {
    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;
    playerPos = (gbufferModelViewInverse * viewPos).xyz;
    bool plant = abs(gl_Normal.y) < 0.3 && abs(gl_Normal.x) > 0.3 && abs(gl_Normal.z) > 0.3;
    foliage = plant ? 1.0 : 0.0;
    // 板の上の辺だけを風で動かす。根元は動かさない
    if (plant && gl_MultiTexCoord0.t < mc_midTexCoord.t) {
        vec3 world = playerPos + cameraPosition;
        float t = frameTimeCounter;
        float gust = 0.6 + 0.4 * sin(t * 0.37 + world.x * 0.045 + world.z * 0.031);
        float strength = (0.055 + 0.07 * rainStrength) * gust;
        vec3 sway = vec3(sin(t * 1.9 + world.x * 0.8 + world.z * 0.3), 0.0,
                         0.6 * sin(t * 1.4 + world.z * 0.9 + world.x * 0.2)) * strength;
        playerPos += sway;
        viewPos.xyz += transpose(mat3(gbufferModelViewInverse)) * sway;
    }
    gl_Position = gl_ProjectionMatrix * viewPos;
    texcoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    lmcoord = (gl_TextureMatrix[1] * gl_MultiTexCoord1).xy;
    tint = gl_Color;
    normal = gl_Normal;
    // 斜めの板(草や花)は地面と同じ向きとして照らす。板の線が目立たなくなる
    if (abs(normal.y) < 0.3 && abs(normal.x) > 0.3 && abs(normal.z) > 0.3) normal = vec3(0.0, 1.0, 0.0);
}
