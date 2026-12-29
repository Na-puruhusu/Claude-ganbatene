#version 330 compatibility

#include "/lib/distort.glsl"

out vec2 texcoord;
out float alpha;

void main() {
    vec4 clip = gl_ProjectionMatrix * (gl_ModelViewMatrix * gl_Vertex);
    gl_Position = vec4(distortShadow(clip.xyz / clip.w), 1.0);
    texcoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    alpha = gl_Color.a;
}
