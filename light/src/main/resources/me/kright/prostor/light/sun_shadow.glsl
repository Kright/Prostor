// gives: float sunShare(uvec2 light, int number, vec3 place, vec3 triangle)
// gives: vec3 placeInLevel(SunLevelRow level, vec3 place); float shareInLevel(SunRow sun, SunLevelRow level, vec3 at)
// gives: SunRow sunRowAt(uvec2 address); float sunShareBy(SunRow sun, int samplings, vec3 place, vec3 triangle)
// takes: lamp_list, light_numbers, precise_box, shadow_tap, sun_filter
layout(buffer_reference, std430, buffer_reference_align = 16) readonly buffer SunRowAt { SunRow at; };

// how steep the plane of a triangle is along the texels; width: of a texel, as a difference of depth
vec2 slopeOf(vec4 column, vec4 row, vec4 depth, float width, vec3 triangle) {
  if (triangle == vec3(0.0)) return vec2(0.0);
  float across = max(dot(depth.xyz, triangle), 1.0e-6 * length(depth.xyz));
  return -width * width * vec2(dot(column.xyz, triangle), dot(row.xyz, triangle)) / across;
}

float shareOfLevel(ShadowSampling sampling, SunRow sun, SunLevelRow level, vec3 at, vec3 triangle) {
  float width = 1.0 / (sunDepthInWidths * sun.side);
  vec2 slope = slopeOf(level.column, level.row, level.depth, width, triangle);
  bool isShown = all(greaterThan(at.xy, vec2(level.shownX, level.shownY))) && all(lessThan(at.xy, vec2(level.shownEndX, level.shownEndY)));
  // no place that is asked about is near the seam
  vec4 within = vec4(at.xy - mostShadowReach, at.xy + mostShadowReach);
  return sunLit(sampling, ShadowPlace(int(isShown ? level.shown : level.still), sun.side, within, at.xy, at.z, slope, width));
}

float shareOfBox(ShadowSampling sampling, SunBoxRow box, vec3 place, vec3 triangle) {
  vec3 at = inPlanes(box.column, box.row, box.depth, place);
  vec2 slope = slopeOf(box.column, box.row, box.depth, box.width, triangle);
  vec4 within = vec4(box.left, box.top, box.right, box.bottom);
  return sunLit(sampling, ShadowPlace(int(box.map), box.side, within, at.xy, at.z, slope, box.width));
}

SunRow sunRowAt(uvec2 address) { return SunRowAt(address).at; }

vec3 placeInLevel(SunLevelRow level, vec3 place) { return inPlanes(level.column, level.row, level.depth, place); }

// how much of a place is by the map of a level: at its edge the next one takes over
float shareInLevel(SunRow sun, SunLevelRow level, vec3 at) {
  vec3 off = abs(at - vec3(level.eyeX, level.eyeY, level.eyeDepth)) / vec3(level.reach, level.reach, level.reachDeep);
  return clamp(sun.perBand * (1.0 - max(max(off.x, off.y), off.z)), 0.0, 1.0);
}

// the share of the light of a sun; samplings: `shadowOnSurface` or `shadowInAir`
float sunShareBy(SunRow sun, int samplings, vec3 place, vec3 triangle) {
  if (triangle != vec3(0.0) && dot(triangle, sun.towards) <= 0.0) return 0.0;

  float lit = 0.0;
  float left = 1.0;
  for (int i = 0; i < sun.boxCount && left > 0.0; i++) {
    float share = left * shareInBox(sun.boxes.at[i].x, sun.boxes.at[i].y, sun.boxes.at[i].z, sun.boxes.at[i].halfSize, place);
    if (share > 0.0) lit += share * shareOfBox(sun.samplings.at[samplings + 1], sun.boxes.at[i], place, triangle);
    left -= share;
  }
  for (int i = 0; i < sun.levels && left > 0.0; i++) {
    SunLevelRow level = sun.rows.at[i];
    vec3 at = placeInLevel(level, place);
    float share = left * shareInLevel(sun, level, at);
    if (share > 0.0) lit += share * shareOfLevel(sun.samplings.at[samplings], sun, level, at, triangle);
    left -= share;
  }
  return lit + left;
}

// the share of the directional light `number` that gets to a place; triangle: its unit normal, not the interpolated one, 0 in the air
float sunShare(uvec2 light, int number, vec3 place, vec3 triangle) {
  LampList list = lampListAt(light);
  return number == list.sunLight ? sunShareBy(sunRowAt(list.sun), shadowOnSurface, place, triangle) : 1.0;
}
