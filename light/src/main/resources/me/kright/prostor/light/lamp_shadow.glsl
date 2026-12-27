// gives: float lampShare(uvec2 light, int number, vec3 place, vec3 triangle)
// gives: float lampShareBy(LampList list, int samplings, int number, vec3 place, vec3 triangle)
// takes: lamp_list, light_numbers, precise_box, shadow_filter, shadow_tap
// in a face of a map: x to the right, y down, z away from the lamp
vec3 inFace(LampMapRow map, int face, vec3 v) {
  if (map.faces == 1) return vec3(dot(map.right, v), dot(map.down, v), dot(cross(map.right, map.down), v));
  vec3 along = face < 2 ? v.yzx : face < 4 ? v.zxy : v;
  float side = (face & 1) == 0 ? 1.0 : -1.0;
  return vec3(along.x, side * along.y, side * along.z);
}

float shareOfMap(ShadowSampling sampling, LampMapRow map, vec3 place, vec3 triangle) {
  vec3 ray = place - map.from;
  if (triangle != vec3(0.0) && dot(triangle, ray) >= 0.0) return 0.0;

  int face = 0;
  if (map.faces == 6) {
    vec3 size = abs(ray);
    int axis = size.x >= size.y && size.x >= size.z ? 0 : size.y >= size.z ? 1 : 2;
    face = 2 * axis + (ray[axis] < 0.0 ? 1 : 0);
  }
  vec3 at = inFace(map, face, ray);
  if (at.z <= 0.0) return 1.0;

  int tiles[6] = int[6](map.tile0, map.tile1, map.tile2, map.tile3, map.tile4, map.tile5);
  int tile = tiles[face];
  // one of 4096 is an image of its own
  const int cells = (1 << shadowTileBits) - 1, levels = (1 << shadowTileLevelBits) - 1;
  float side = float(shadowTileLeast << (tile >> 2 * shadowTileBits & levels));
  vec2 corner = float(shadowTileLeast) * vec2(tile & cells, tile >> shadowTileBits & cells);
  // the depth is steep / z less a constant, and 1 / z of a plane is even over the texels
  float steep = map.near * map.far / (map.far - map.near);
  vec3 plane = inFace(map, face, triangle);
  float off = dot(plane, at);
  vec2 texels = vec2(map.texelsX, map.texelsY);
  // the bias is that of the wider side of a texel
  return litShare(sampling, ShadowPlace(int(uint(tile) >> 2 * shadowTileBits + shadowTileLevelBits), max(side, float(shadowPageSide)), vec4(corner, corner + side), corner + vec2(map.middleX, map.middleY) + texels * at.xy / at.z,
    steep * (1.0 / at.z - 1.0 / map.far), off == 0.0 ? vec2(0.0) : steep * plane.xy / (texels * off), steep / (at.z * min(texels.x, texels.y))));
}

// samplings: `shadowOnSurface` or `shadowInAir`
float lampShareBy(LampList list, int samplings, int number, vec3 place, vec3 triangle) {
  if (number >= list.mapped) return 1.0;
  LampMapRow map = list.maps.at[2 * number];

  // Two maps at most, the other one by its share: that whose place `map` takes, or beside the edge of a box the common one. A third call of the filter,
  // or a loop around one, made all pixels 9 to 27 % slower, those that no box has too.
  int before = map.before;
  int sampling = samplings;
  float share = map.share;
  for (int i = map.boxes; i >= 0;) {
    BoxRow box = list.boxes.at[list.boxMaps.at[i].box];
    float inBox = shareInBox(box.x, box.y, box.z, box.halfSize, place);
    if (inBox > 0.0) {
      map = list.boxMaps.at[i];
      before = inBox < 1.0 ? 2 * number : -1;
      share = 1.0 - inBox;
      sampling = samplings + 1;
      break;
    }
    i = list.boxMaps.at[i].before;
  }
  if (map.faces <= 0) return map.faces == 0 ? 1.0 : 0.0;

  float lit = shareOfMap(list.samplings.at[sampling], map, place, triangle);
  if (before < 0) return lit;
  LampMapRow other = list.maps.at[before];
  return mix(lit, other.faces > 0 ? shareOfMap(list.samplings.at[samplings], other, place, triangle) : other.faces == 0 ? 1.0 : 0.0, share);
}

// the share of the light of the lamp `number` that gets to a place; triangle: its unit normal, not the interpolated one, 0 in the air
float lampShare(uvec2 light, int number, vec3 place, vec3 triangle) {
  LampList list = lampListAt(light);
  return lampShareBy(list, shadowOnSurface, number, place, triangle);
}
