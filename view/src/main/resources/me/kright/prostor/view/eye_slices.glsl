// gives: vec3 sliceWay(EyeSlices map, vec2 at); vec2 slicePlace(EyeSlices map, vec3 direction)
// gives: float sliceAt(EyeSlices map, float metres); float sliceBegins(EyeSlices map, float slice)
// gives: ivec2 sliceTexel(ivec2 tile, ivec2 texel, int slice); vec4 sliceOfTable(uint table, uint linear, EyeSlices map, int coarser, vec2 at, int slice)
// gives: vec4 sliceBefore(uint whole, uint volume, uint linear, EyeSlices map, vec2 at, float metres)
// takes: eye_field, table

// a unit vector of the world through a place of the map, in texels
vec3 sliceWay(EyeSlices map, vec2 at) {
  vec3 ray = normalize(rayOnMap(vec2(map.cornerX, map.cornerY) + at * map.texel));
  return ray.x * map.right + ray.y * map.up + ray.z * map.ahead;
}

vec2 slicePlace(EyeSlices map, vec3 direction) {
  vec3 ray = vec3(dot(direction, map.right), dot(direction, map.up), dot(direction, map.ahead));
  return (placeOnMap(ray) - vec2(map.cornerX, map.cornerY)) / map.texel;
}

// Slices are thin before the eye and thicker far away: in logarithms from `evenly` on, even before that.
float sliceAt(EyeSlices map, float metres) {
  return log(1.0 + metres / map.evenly) / map.sliceRate;
}

// where a slice begins
float sliceBegins(EyeSlices map, float slice) {
  return map.evenly * (exp(slice * map.sliceRate) - 1.0);
}

// The slices of a table are tiles of one image, eight in a row.
ivec2 sliceTexel(ivec2 tile, ivec2 texel, int slice) {
  return ivec2(slice & 7, slice >> 3) * tile + texel;
}

// `at` is in texels of the map, a texel of the table is `coarser` times as wide
vec4 sliceOfTable(uint table, uint linear, EyeSlices map, int coarser, vec2 at, int slice) {
  vec2 tile = vec2(map.width, map.height) / float(coarser);
  // not on the middle of the outer texels: by a last bit the next tile would be read with them, and nobody may have written it
  vec2 inside = clamp(at / float(coarser), vec2(0.51), tile - 0.51);
  vec2 tiles = vec2(8.0, float((map.slices + 7) / 8));
  return textureLod(sampler2D(textures[table], samplers[linear]), (vec2(slice & 7, slice >> 3) + inside / tile) / tiles, 0.0);
}

// What is before a place: the light it gives in rgb, the share it lets through in a. `whole`: all the way, a texel for one of the map; `volume`: up to the end of each
// slice, half as fine, the texel i is that of 2 i. metres below 0: the whole way
vec4 sliceBefore(uint whole, uint volume, uint linear, EyeSlices map, vec2 at, float metres) {
  vec4 all = textureLod(sampler2D(textures[whole], samplers[linear]), at / vec2(map.width, map.height), 0.0);
  if (metres < 0.0 || all.a >= 1.0) return all;

  vec2 coarse = at + 0.5;
  float ends = min(sliceAt(map, metres), float(map.slices)) - 1.0;
  int slice = int(floor(ends));
  vec4 nearer = slice < 0 ? vec4(0.0, 0.0, 0.0, 1.0) : sliceOfTable(volume, linear, map, 2, coarse, slice);
  vec4 farther = sliceOfTable(volume, linear, map, 2, coarse, min(slice + 1, map.slices - 1));
  vec4 here = mix(nearer, farther, ends - float(slice));

  // what the finer picture knows of the whole way goes in by the share of it that is before the place
  vec4 last = sliceOfTable(volume, linear, map, 2, coarse, map.slices - 1);
  vec4 share = vec4(clamp(here.rgb / max(last.rgb, vec3(1e-9)), 0.0, 1.0), clamp((1.0 - here.a) / max(1.0 - last.a, 1e-6), 0.0, 1.0));
  vec4 seen = here + share * (all - last);
  return vec4(max(seen.rgb, vec3(0.0)), clamp(seen.a, 0.0, 1.0));
}
