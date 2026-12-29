#version 330 compatibility

uniform sampler2D gtexture;

in vec2 texcoord;
in float alpha;

layout(location = 0) out vec4 outColor;

void main() {
    vec4 color = texture(gtexture, texcoord);
    if (color.a < 0.5) discard;
    outColor = color;
}
