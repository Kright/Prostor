// gives: float coveredUv; vec4 sampled(int map, vec2 uv); vec4 sampled(int map, int samplerIndex, vec2 uv)
// takes: map_handle, table

// How much of the uv is covered by what looks at a surface through a ray, for that has no pixels beside it; negative for what a pixel sees itself.
float coveredUv = -1.0;

// the index of a sampler comes from `device.samplers`
vec4 sampled(int map, int samplerIndex, vec2 uv) {
  int image = imageOf(map);
  if (coveredUv >= 0.0) {
    vec2 size = vec2(textureSize(sampler2D(textures[nonuniformEXT(image)], samplers[nonuniformEXT(samplerIndex)]), 0));
    return textureLod(sampler2D(textures[nonuniformEXT(image)], samplers[nonuniformEXT(samplerIndex)]), uv, log2(max(coveredUv * max(size.x, size.y), 1e-6)));
  }
  return texture(sampler2D(textures[nonuniformEXT(image)], samplers[nonuniformEXT(samplerIndex)]), uv);
}

// as the `Texture` of a map of the slot says; the handle of an image alone is smooth and repeated
vec4 sampled(int map, vec2 uv) {
  return sampled(map, samplerOf(map), uv);
}
