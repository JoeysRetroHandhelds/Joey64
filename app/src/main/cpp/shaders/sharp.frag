#version 450
// Sharp pixels in one pass (vk_sharp.cpp): what the two blits give, the picture enlarged k times with hard edges and
// then scaled linearly to the size shown. The linear step mixes the enlarged picture's pixels i and i + 1 by f; they come
// from the game's pixels a and b, the same one or neighbours, so one linear read between a and b is that mix.
layout(set = 0, binding = 0) uniform highp sampler2D img;
layout(push_constant) uniform Push {
    highp vec4 to;   // the picture's top left on the screen; enlarged pixels per screen pixel
    highp vec4 by;   // 1 / k; the kept part's last pixel
    highp vec4 from; // the kept part's top left in the picture read; 1 / that picture's size
} pc;
layout(location = 0) out highp vec4 colour;

void main() {
    highp vec2 p = (gl_FragCoord.xy - pc.to.xy) * pc.to.zw - 0.5;
    highp vec2 i = floor(p);
    highp vec2 a = clamp(floor((i + 0.5) * pc.by.xy), vec2(0.0), pc.by.zw);
    highp vec2 b = clamp(floor((i + 1.5) * pc.by.xy), vec2(0.0), pc.by.zw);
    colour = vec4(textureLod(img, (pc.from.xy + a + 0.5 + (b - a) * (p - i)) * pc.from.zw, 0.0).rgb, 1.0);
}
