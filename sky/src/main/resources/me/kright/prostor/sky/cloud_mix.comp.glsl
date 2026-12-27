// gives: void main()
// takes: cloud_mix_push, table

// one table between two of the same size
void main() {
  ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
  if (any(greaterThanEqual(texel, imageSize(storages[push.target])))) return;

  vec4 first = texelFetch(sampler2D(textures[push.first], samplers[push.linear]), texel, 0);
  vec4 second = texelFetch(sampler2D(textures[push.second], samplers[push.linear]), texel, 0);
  imageStore(storages[push.target], texel, mix(first * vec4(vec3(push.firstScale), 1.0), second * vec4(vec3(push.secondScale), 1.0), push.share));
}
