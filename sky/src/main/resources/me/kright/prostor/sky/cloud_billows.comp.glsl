// gives: void main()
// takes: cloud_billows_push, cloud_noise, table

// balls on balls in a cube that repeats: a layer has its own in red and those of the next one in green, so one reading goes between the two

float billows(vec3 at) {
  vec3 bent = at + 0.03 * vec3(cloudWaves(at * 4.0, ivec3(4), 1u), cloudWaves(at * 4.0, ivec3(4), 2u), cloudWaves(at * 4.0, ivec3(4), 3u));
  return 0.55 * cloudBalls(bent * 4.0, 4, 7u) + 0.28 * cloudBalls(bent * 8.0, 8, 8u) + 0.17 * cloudBalls(bent * 16.0, 16, 9u);
}

void main() {
  ivec3 texel = ivec3(gl_GlobalInvocationID);
  vec3 at = (vec3(texel) + 0.5) / vec3(push.side, push.side, push.layerCount);
  imageStore(storages[push.layers.at[texel.z]], texel.xy, vec4(billows(at), billows(at + vec3(0.0, 0.0, 1.0 / float(push.layerCount))), 0.0, 1.0));
}
