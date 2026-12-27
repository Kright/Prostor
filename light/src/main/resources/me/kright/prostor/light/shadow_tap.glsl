// gives: struct ShadowPlace; struct ShadowPlane; ShadowPlane shadowPlane(ShadowSampling sampling, ShadowPlace place)
// gives: float litTap(ShadowSampling sampling, ShadowPlace place, ShadowPlane plane, vec2 texel, vec2 at)
// takes: table
// a place as a map of shadows sees it; depth is 1 near the light and 0 far from it, lengths are in texels of the image, y down
struct ShadowPlace {
  int map;       // in `textures`
  float side;    // of the image
  vec4 within;   // the least x and y and the ends: no texel outside is read, the last one stands for those beyond
  vec2 at;       // a torus is asked past its side too
  float depth;
  vec2 slope;    // of depth, a texel along x and y in the plane of the triangle; finite
  float width;   // of a texel, as a difference of depth there
};

// what texels around a place are compared with, or things would shade themselves
struct ShadowPlane {
  vec2 slope;     // of depth, not too steep
  float allowed;  // nearer to the light by so much
  vec2 least;     // the middles of the first texel `within` and of the last one
  vec2 most;
  float ofSide;
};

ShadowPlane shadowPlane(ShadowSampling sampling, ShadowPlace place) {
  float steepest = 100.0 * place.width;
  vec2 slope = clamp(place.slope, vec2(-steepest), vec2(steepest));
  float allowed = sampling.steps + sampling.texels * place.width + sampling.slope * length(slope);
  return ShadowPlane(slope, allowed, place.within.xy + 0.5, place.within.zw - 0.5, 1.0 / place.side);
}

// The share of two by two texels that are lit, by one tap between them; texel: the middle of that with the least x and y
float litTap(ShadowSampling sampling, ShadowPlace place, ShadowPlane plane, vec2 texel, vec2 at) {
  // of the four the one where the plane is nearest to the light: one depth is compared with them all
  vec2 nearest = clamp(texel + step(vec2(0.0), plane.slope), plane.least, plane.most);
  float depth = place.depth + plane.allowed + dot(nearest - place.at, plane.slope);
  vec2 tap = clamp(at, plane.least, plane.most);
  return textureLod(sampler2DShadow(textures[nonuniformEXT(place.map)], shadowSamplers[sampling.comparing]), vec3(tap * plane.ofSide, depth), 0.0);
}
