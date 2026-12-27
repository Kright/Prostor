// gives: void main()
// takes: letter_field, signal, table
#extension GL_EXT_samplerless_texture_functions : require
layout(push_constant) uniform Push { TextPush push; };
layout(location = 0) in vec2 texel;
layout(location = 0) out vec4 shown;

// a letter and its rim, which is not seen through the letter, blended with what the pass holds
void main() {
  float field = textureLod(sampler2D(textures[push.sheet], samplers[push.linear]), texel / vec2(textureSize(textures[push.sheet], 0)), 0.0).r;
  // pixels inward from the edge of the letter
  float inside = (field * 255.0 - fieldEdge) / fieldSteps * push.scale;
  vec4 color = unpackUnorm4x8(uint(push.color));
  vec4 edge = unpackUnorm4x8(uint(push.edge));
  float covered = clamp(inside + 0.5, 0.0, 1.0);
  edge.a *= smoothstep(-fieldReach * push.scale, 0.0, inside) * (1.0 - covered) * color.a;
  color.a *= covered;
  float alpha = color.a + edge.a;
  if (alpha == 0.0) discard;
  shown = vec4(pageSignal(push.signal, (color.rgb * color.a + edge.rgb * edge.a) / alpha, push.paper), alpha);
}
