// gives: void main()
// takes: environment, eye_slices, places, smoke_cabin, smoke_columns_push, smoke_grid, smoke_hue, smoke_noise, smoke_numbers, smoke_reach, smoke_scatter, table

// The light and the dark of all puffs along the ways of a map. A group finds the puffs before it; they come by their near sides, so a slice that no later
// puff can reach is lit at once, and only the slices the puffs of now can touch are kept.
shared uint found[smokePuffWords];
// of a thread: the depth, its square, the depth times the logarithm of the detail, the depth times the slope of it
// 24 of them take 0.9 ms more on the Steam Deck; with 48 slices these are 7.4 m, as wide as smoke gets
const int keptSlices = 16;
shared uvec2 ring[64][keptSlices];

vec4 smokeDetail(vec3 at) {
  float z = fract(at.z) * float(smokeNoiseSide) - 0.5;
  float below = floor(z);
  return mix(textureLod(sampler2DArray(arrays[push.noise], samplers[push.repeating]), vec3(at.xy, mod(below, float(smokeNoiseSide))), 0.0),
             textureLod(sampler2DArray(arrays[push.noise], samplers[push.repeating]), vec3(at.xy, mod(below + 1.0, float(smokeNoiseSide))), 0.0), z - below);
}

// the share of the depth of a puff that is behind when a way has gone from -1, its near side, to `at`
float smokePassed(float at) {
  float u = clamp(at, -1.0, 1.0);
  return 0.5 + 0.9375 * u * (1.0 - u * u * (2.0 / 3.0 - 0.2 * u * u));
}

void findPuffs(SmokeData d) {
  vec3 middle = sliceWay(d.map, vec2(gl_WorkGroupID.xy) * 8.0 + 4.0);
  // with a border: what is beside smoke is written as well, for a texel is read together with its neighbours
  float wide = d.map.texel * 9.7;
  for (int word = int(gl_LocalInvocationIndex); word < (d.count + 31) / 32; word += 64) {
    uint bits = 0u;
    for (int i = 32 * word; i < min(32 * word + 32, d.count); i++) {
      vec3 to = d.puffs.at[i].center - d.map.eye;
      float radius = d.puffs.at[i].radius;
      float along = dot(to, middle);
      float aside = sqrt(max(dot(to, to) - along * along, 0.0));
      if (along > -radius && (aside * 0.98 < radius + max(along, 0.0) * wide || dot(to, to) < radius * radius)) bits |= 1u << (i & 31);
    }
    found[word] = bits;
  }
}

void main() {
  SmokeData d = push.data.at[0];
  uint me = gl_LocalInvocationIndex;
  ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
  vec2 at = vec2(texel) + 0.5;
  findPuffs(d);
  for (int k = 0; k < keptSlices; k++) ring[me][k] = uvec2(0u);
  barrier();

  int words = (d.count + 31) / 32;
  uint any = 0u;
  for (int word = 0; word < words; word++) any |= found[word];
  if (any == 0u) {
    imageStore(storages[push.whole], texel, vec4(0.0, 0.0, 0.0, 1.0));
    return;
  }

  vec3 way = sliceWay(d.map, at);
  bool isStored = (texel.x & 1) == 0 && (texel.y & 1) == 0;
  ivec2 tile = ivec2(d.map.width, d.map.height) / 2;
  int slices = d.map.slices;
  // the detail is finer than the cells: billows are shaded by their slope to where most of the light comes from
  vec3 key = normalize(d.toSun + vec3(0.0, 0.6, 0.0));
  vec3 sun = d.sun * (smokeScale * smokeLobe(dot(way, d.toSun), smokeForward));
  vec3 light = vec3(0.0);
  vec2 cabins[smokeMostCabins];
  for (int i = 0; i < d.cabinCount; i++) cabins[i] = cabinWay(d.cabins.at[i], d.map.eye, way);
  float through = 1.0;
  float near = 0.0;
  int now = 0;
  int word = 0;
  uint bits = found[0];
  bool isMore = true;
  while (true) {
    GpuPuff puff;
    int until = slices;
    if (isMore) {
      while (bits == 0u && word < words - 1) bits = found[++word];
      isMore = bits != 0u;
      if (isMore) {
        // not below 0: llvmpipe reads for those too who have no bits left
        puff = d.puffs.at[32 * word + max(findLSB(bits), 0)];
        bits &= bits - 1u;
        until = min(int(sliceAt(d.map, puff.nearest)), slices - 1);
      }
    }

    // nothing more comes into the slices before this puff
    while (now < until) {
      float farther = sliceBegins(d.map, float(now + 1));
      uvec2 kept = ring[me][now & (keptSlices - 1)];
      if (kept.x != 0u) {
        ring[me][now & (keptSlices - 1)] = uvec2(0u);
        vec4 sums = vec4(unpackHalf2x16(kept.x), unpackHalf2x16(kept.y));
        for (int i = 0; i < d.cabinCount; i++) {
          float open = 1.0 - clamp(min(cabins[i].y, farther) - max(cabins[i].x, near), 0.0, farther - near) / (farther - near);
          sums *= vec4(open, open * open, open, open);
        }
        if (sums.x > 1e-4 && through > 0.004) {
          // the mean of many details is grey: as if there were one, the contrast stays
          float puffs = clamp(sums.x / sqrt(max(sums.y, 1e-7)), 1.0, 5.0);
          float depth = sums.x * exp(clamp(-sums.z / sums.x * puffs, -3.0, 3.0));
          vec4 around = sliceOfTable(push.light, d.cells.linear, d.map, 4, at, now);
          float slope = sums.w / sums.x;
          float side = 0.5 + 0.5 * slope / sqrt(slope * slope + 9.0);
          // a thin veil has no sides
          float solid = 1.0 - exp(-1.2 * depth);
          vec3 place = d.map.eye + way * (0.5 * (near + farther));
          vec3 sunHere = smokeIsFar ? sun * sunThrough(push.below, place) : sun;
          vec3 lit = around.rgb * mix(1.0, 0.70 + 0.55 * side, solid) + sunHere * around.w * mix(1.0, 0.45 + 1.1 * side, 0.8 * solid);
          vec3 passed = smokeThrough(depth, d.unlike);
          vec3 color = d.isTinted != 0 ? smokeTint(d.cells, push.tints, place) : vec3(smokeAlbedo);
          vec3 share = smokeOfGreen(through, d.unlike) * (1.0 - passed);
          if (smokeIsFar) {
            vec3 added;
            vec3 left = airShare(push.below, d.map.eye, place, added);
            light += share * (color * lit * left + added * smokeScale);
          } else {
            light += share * color * lit;
          }
          through *= passed.g;
        }
      }
      if (isStored) imageStore(storages[push.volume], sliceTexel(tile, texel / 2, now), vec4(light, through));
      near = farther;
      now++;
    }
    if (!isMore) break;
    if (through <= 0.004) {
      isMore = false;
      continue;
    }

    vec3 to = puff.center - d.map.eye;
    float along = dot(to, way);
    float aside2 = (dot(to, to) - along * along) / (puff.radius * puff.radius);
    if (aside2 >= 1.0) continue;

    float share = sqrt(1.0 - aside2);
    float half_ = puff.radius * share;
    float depth = puff.density * puff.radius * (16.0 / 15.0) * share * share * share * share * share;
    if (depth < 1e-4 || along + half_ < 0.0) continue;

    // the detail is that of a place on the near side of the puff, in the axes of the puff
    vec3 inside = (way * max(along - 0.45 * half_, 0.0) - to) / puff.radius;
    vec4 inverse = vec4(puff.rotor.x, -puff.rotor.yzw);
    vec4 noise = smokeDetail(turned(inverse, inside) * puff.fineness + puff.detail);
    float detail = puff.billows * (noise.w - smokeNoiseMean) / smokeNoiseSpread;
    // of the logarithm of the density, in radii: that of the ball and that of the detail
    vec3 outwards = 4.0 * inside / max(1.0 - dot(inside, inside), 0.15);
    float slope = dot(outwards, key) + 0.8 * puff.billows * puff.fineness * dot((noise.xyz - 0.5) * (16.0 / smokeNoiseSpread), turned(inverse, key));
    // so that as much is there on the whole as in an even puff; 0.5 would be right for a noise of Gauss, this one is measured
    depth *= exp(-0.44 * puff.billows * puff.billows);

    int first = clamp(int(sliceAt(d.map, max(along - half_, 0.0))), now, slices - 1);
    int last = min(clamp(int(sliceAt(d.map, along + half_)), first, slices - 1), now + keptSlices - 1);
    float done = smokePassed(-along / half_);
    for (int k = first; k <= last; k++) {
      float end = k == last ? 1.0 : smokePassed((sliceBegins(d.map, float(k + 1)) - along) / half_);
      float part = depth * max(end - done, 0.0);
      done = end;
      vec4 sums = vec4(unpackHalf2x16(ring[me][k & (keptSlices - 1)].x), unpackHalf2x16(ring[me][k & (keptSlices - 1)].y)) + part * vec4(1.0, part, detail, slope);
      ring[me][k & (keptSlices - 1)] = uvec2(packHalf2x16(sums.xy), packHalf2x16(sums.zw));
    }
  }
  imageStore(storages[push.whole], texel, vec4(light, through));
}
