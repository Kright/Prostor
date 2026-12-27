// gives: float sunLit(ShadowSampling sampling, ShadowPlace place)
// takes: light_numbers, shadow_filter, shadow_tap, table
// Of a disc as wide as the penumbra of what casts there. The taps of both spirals stand still over the texels' own fractions: no grain
float throughDisc(ShadowSampling sampling, ShadowPlace place) {
  // tangent of the angle from the middle of the sun, or of the moon, to its edge
  const float ofSun = 0.00465;
  // texels
  const float least = 2.0, most = mostShadowReach - 1.0;
  const int searches = 16, mostTaps = 32;
  const mat2 turn = mat2(-0.7373688, 0.6754903, -0.6754903, -0.7373688);
  ShadowPlane plane = shadowPlane(sampling, place);
  float spread = ofSun / place.width;
  // past the far side of the map, where it is empty, nothing casts
  float deepest = max(place.depth, 0.0);
  float reach = clamp(spread * (1.0 - deepest), least, most);

  float found = 0.0, far = 0.0;
  vec2 way = vec2(1.0, 0.0);
  for (int i = 0; i < searches; i++) {
    float part = (float(i) + 0.5) / float(searches);
    vec2 at = clamp(place.at + part * reach * way, plane.least, plane.most);
    way = turn * way;
    vec2 corner = floor(at - 0.5) + 1.0;
    float hits = part * (1.0 - litTap(sampling, place, plane, corner - 0.5, at));
    // the nearest to the light of the four stands for those that are nearer than the plane: to weigh each keeps more registers and takes longer
    vec4 depths = textureGather(sampler2D(textures[nonuniformEXT(place.map)], samplers[sampling.plain]), clamp(corner, plane.least + 0.5, plane.most - 0.5) * plane.ofSide, 0);
    float deep = hits * max(max(max(depths.x, depths.y), max(depths.z, depths.w)) - deepest, 0.0);
    // of what is aside only that counts whose penumbra gets here, and the near more than the far: else a post in the penumbra of a roof grows thin
    float own = max(spread * deep / max(hits, 1.0e-6), least);
    float weight = clamp(0.5 + (own - part * reach) / 8.0, 0.0, 1.0) / (own * own);
    found += weight * hits;
    far += weight * deep;
  }
  if (found == 0.0) return 1.0;

  float radius = clamp(spread * far / found, least, reach);
  // a tap is two texels wide, so a narrow one needs fewer
  int taps = min(int(4.0 * radius * radius), mostTaps);
  float sum = 0.0;
  way = vec2(1.0, 0.0);
  for (int i = 0; i < taps; i++) {
    vec2 at = place.at + sqrt((float(i) + 0.5) / float(taps)) * radius * way;
    way = turn * way;
    sum += litTap(sampling, place, plane, floor(at - 0.5) + 0.5, at);
  }
  return sum / float(taps);
}

// another kind is asked for in the air, and when the settings are not gone over to yet
float sunLit(ShadowSampling sampling, ShadowPlace place) { return sampling.kind == penumbraShadows ? throughDisc(sampling, place) : litShare(sampling, place); }
