// gives: vec3 mirrored(SeenGlass glass, vec2 texel)
// takes: table
vec3 mirrored(SeenGlass glass, vec2 texel) {
  vec2 size = vec2(textureSize(sampler2D(textures[nonuniformEXT(glass.picture)], samplers[nonuniformEXT(glass.filtering)]), 0));
  return textureLod(sampler2D(textures[nonuniformEXT(glass.picture)], samplers[nonuniformEXT(glass.filtering)]), texel / size, 0.0).rgb;
}
