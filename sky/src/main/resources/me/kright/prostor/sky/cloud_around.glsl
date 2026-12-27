// gives: const ivec2 cloudSphereSize
// gives: vec4 cloudsAround(CloudsAround a, SkyPlanet planet, vec3 from, vec3 direction, float metres, float wide)
// takes: cloud_ways, eye_slices, sky_numbers, table

// How clouds are read by who is among them or over them. Near ones are in slices by distance: finely for what the displays show, by `EyeSlices`, and coarsely for all
// directions; far ones are in two pictures, of the upper and of the lower half of directions, that know how far they are

layout(buffer_reference, std430, buffer_reference_align = 16) readonly buffer CloudsAroundRef { CloudsAround at[]; };

// all directions in one table of a slice: the upper half, and the lower one below it
const ivec2 cloudSphereSize = ivec2(cloudSphereSide, 2 * cloudSphereSide);

vec4 cloudSliceHalf(CloudsAround a, int linear, vec2 at, bool isLower, int slice) {
  vec2 inside = clamp(at * float(cloudSphereSide), 0.5, float(cloudSphereSide) - 0.5);
  if (isLower) inside.y += float(cloudSphereSide);
  vec2 tiles = vec2(8.0, float((a.map.slices + 7) / 8));
  return textureLod(sampler2D(textures[a.around], samplers[linear]), (vec2(slice & 7, slice >> 3) + inside / vec2(cloudSphereSize)) / tiles, 0.0);
}

// Pictures of the upper and the lower half of directions end half a texel from the horizontal: between them it goes from one to the other. The share of the own half
float cloudHalfShare(vec2 at, int side) {
  vec2 inside = 0.5 - abs(at - 0.5);
  return min(0.5 + min(inside.x, inside.y) * float(side), 1.0);
}

vec4 cloudSliceAround(CloudsAround a, int linear, vec2 at, bool isLower, int slice) {
  vec4 seen = cloudSliceHalf(a, linear, at, isLower, slice);
  float share = cloudHalfShare(at, cloudSphereSide);
  return share < 1.0 ? mix(cloudSliceHalf(a, linear, at, !isLower, slice), seen, share) : seen;
}

// rgb: cd/m2 by the scale of the pictures, a: the share let through; up to `metres`, below 0 for all of them
vec4 cloudsNear(CloudsAround a, int linear, vec3 direction, float metres) {
  vec2 at = slicePlace(a.map, direction);
  if (all(greaterThan(at, vec2(-1.0))) && all(lessThan(at, vec2(a.map.width, a.map.height) + 1.0))) return sliceBefore(a.whole, a.volume, linear, a.map, at, metres);

  at = cloudPlace(vec3(direction.x, abs(direction.y), direction.z));
  float ends = (metres < 0.0 ? float(a.map.slices) : min(sliceAt(a.map, metres), float(a.map.slices))) - 1.0;
  int slice = int(floor(ends));
  vec4 nearer = slice < 0 ? vec4(0.0, 0.0, 0.0, 1.0) : cloudSliceAround(a, linear, at, direction.y < 0.0, slice);
  return mix(nearer, cloudSliceAround(a, linear, at, direction.y < 0.0, min(slice + 1, a.map.slices - 1)), ends - float(slice));
}

vec4 cloudHalves(int upper, int lower, int linear, vec3 way, float mip) {
  bool isLower = way.y < 0.0;
  vec2 at = cloudPlace(vec3(way.x, abs(way.y), way.z));
  vec4 seen = textureLod(sampler2D(textures[nonuniformEXT(isLower ? lower : upper)], samplers[linear]), at, mip);
  float share = cloudHalfShare(at, textureSize(sampler2D(textures[upper], samplers[linear]), 0).x);
  return share < 1.0 ? mix(textureLod(sampler2D(textures[nonuniformEXT(isLower ? upper : lower)], samplers[linear]), at, mip), seen, share) : seen;
}

// of a picture drawn from another place: each cloud is found there by how far it is. from: m from the origin of the frame
vec4 cloudsFar(CloudSphere s, int linear, vec3 from, vec3 direction, float metres, float wide) {
  vec3 begin = from + s.toKey;
  float along = dot(direction, begin);
  vec3 way = direction;
  for (int i = 0; i < 2; i++) way = begin + direction * max(cloudHalves(s.metres, s.metresLower, linear, way, 0.0).r - along, 100.0);
  float side = float(textureSize(sampler2D(textures[s.upper], samplers[linear]), 0).x);
  vec4 seen = cloudHalves(s.upper, s.lower, linear, way, wide > 0.0 ? log2(max(wide * side * 0.35, 1.01)) : 0.0);
  seen.rgb /= s.scale;
  if (metres < 0.0) return seen;

  vec4 there = cloudHalves(s.metres, s.metresLower, linear, way, 0.0);
  float share = smoothstep(-1.7, 1.7, (metres + along - there.r) / (there.g + 30.0));
  float left = pow(max(seen.a, 1e-4), share);
  return vec4(seen.rgb * ((1.0 - left) / max(1.0 - seen.a, 1e-4)), left);
}

// of one picture for an eye that is near them, up to `metres`; below the layer it may still be one for who is under it
vec4 cloudsAsFar(CloudsAround a, CloudSphere s, SkyPlanet planet, vec3 from, vec3 direction, float metres, float wide) {
  if (s.isUp != 0) return cloudsFar(s, a.linear, from, direction, metres, wide);
  if (metres >= 0.0) return vec4(0.0, 0.0, 0.0, 1.0);

  float rise = max(direction.y, 0.0);
  float height = max(a.originHeight + from.y, 0.5);
  float to = height < a.middle - 100.0 ? cloudWayTo(planet, height, rise, a.middle) : 1e4;
  float side = float(textureSize(sampler2D(textures[s.upper], samplers[a.linear]), 0).x);
  float mip = log2(max(max(wide, -4.0 * direction.y) * side * 0.35, 1.01));
  vec4 seen = textureLod(sampler2D(textures[s.upper], samplers[a.linear]), cloudPlace(from + vec3(direction.x, rise, direction.z) * to + s.toKey), mip);
  return vec4(seen.rgb / s.scale, seen.a);
}

// Heaped clouds for an eye that is near them, or over them. metres: below 0 for all of them. rgb: cd/m2 with the air before them; a: the share let through
vec4 cloudsAround(CloudsAround a, SkyPlanet planet, vec3 from, vec3 direction, float metres, float wide) {
  vec3 aside = from - a.map.eye;
  if (dot(aside, aside) > 2500.0) {
    // what is far from the eye sees the clouds that the eye does, where its own way meets the middle of the layer
    float height = max(a.originHeight + from.y, 0.5);
    if (height > a.middle - 10.0 || direction.y < 0.002) return vec4(0.0, 0.0, 0.0, 1.0);
    float to = cloudWayTo(planet, height, direction.y, a.middle);
    if (metres >= 0.0 && metres < to) return vec4(0.0, 0.0, 0.0, 1.0);
    direction = normalize(aside + direction * to);
    from = a.map.eye;
    metres = -1.0;
  }
  vec4 near = vec4(0.0, 0.0, 0.0, 1.0);
  if (a.reach > 0.0) {
    near = cloudsNear(a, a.linear, direction, metres);
    near.rgb /= a.scale;
    if (near.a <= 0.0 || (metres >= 0.0 && metres < a.farFrom)) return near;
  }
  vec4 far = mix(cloudsAsFar(a, a.first, planet, from, direction, metres, wide), cloudsAsFar(a, a.second, planet, from, direction, metres, wide), a.share);
  return vec4(near.rgb + near.a * far.rgb, near.a * far.a);
}
