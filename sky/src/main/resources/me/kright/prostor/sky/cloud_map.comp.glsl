// gives: void main()
// takes: cloud_map_push, cloud_noise, table

// The map of a tile. x: the field of heaped clouds, spread evenly from 0 to 1, so as much of the sky is over 1 - cover as the cover says; y: streaks of the thin
// layer, z: its patches. Evenly by three passes: the field is counted, the counts are summed up, and each place gets its rank

const float cloudLowest = -1.5;
const float cloudHighest = 3.0;

float heaped(vec2 at, uint seed) {
  vec2 bent = at + 0.012 * vec2(cloudWaves(vec3(at * 12.0, 0.5), ivec3(12), seed + 1u), cloudWaves(vec3(at * 12.0, 0.5), ivec3(12), seed + 2u));
  float wide = cloudWaves(vec3(bent * 4.0, 0.3), ivec3(4), seed + 3u) + 0.5 * cloudWaves(vec3(bent * 8.0, 0.3), ivec3(8), seed + 4u);
  float heaps = 0.62 * cloudHeaps(bent * 10.0, 10, seed + 5u) + 0.30 * cloudHeaps(bent * 23.0, 23, seed + 6u) + 0.16 * cloudHeaps(bent * 51.0, 51, seed + 7u);
  return heaps + 0.75 * wide;
}

// waves drawn out along x, bent by wider ones
float streaks(vec2 at, uint seed) {
  vec2 bent = at + 0.05 * vec2(cloudWaves(vec3(at * 5.0, 0.7), ivec3(5), seed + 8u), cloudWaves(vec3(at * 5.0, 0.7), ivec3(5), seed + 9u));
  float sum = 0.0;
  float share = 1.0;
  for (int i = 0; i < 6; i++) {
    int period = 3 << i;
    sum += share * (1.0 - 2.2 * abs(cloudWaves(vec3(bent * vec2(period, 3 * period), 0.2), ivec3(period, 3 * period, 1), seed + 10u + uint(i))));
    share *= 0.62;
  }
  return sum / 2.6;
}

void main() {
  ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
  int place = texel.y * push.side + texel.x;
  if (push.pass_ == 1) {
    if (place != 0) return;

    int sum = 0;
    for (int i = 0; i < push.countOfCounts; i++) {
      sum += push.counts.at[i];
      push.counts.at[i] = sum;
    }
    return;
  }

  vec2 at = (vec2(texel) + 0.5) / float(push.side);
  uint seed = uint(push.seed - 1) * 41u + 13u;
  if (push.pass_ == 0) {
    float field = clamp((heaped(at, seed) - cloudLowest) / (cloudHighest - cloudLowest), 0.0, 0.9999);
    push.fields.at[place] = field;
    atomicAdd(push.counts.at[int(field * float(push.countOfCounts))], 1);
    return;
  }

  float bin = push.fields.at[place] * float(push.countOfCounts);
  int below = int(bin) == 0 ? 0 : push.counts.at[int(bin) - 1];
  float rank = mix(float(below), float(push.counts.at[int(bin)]), fract(bin)) / float(push.side * push.side);
  float patches = cloudWaves(vec3(at * 3.0, 0.4), ivec3(3), seed + 20u) + 0.5 * cloudWaves(vec3(at * 7.0, 0.4), ivec3(7), seed + 21u);
  imageStore(storages[push.target], texel, vec4(rank, streaks(at, seed), patches, 1.0));
}
