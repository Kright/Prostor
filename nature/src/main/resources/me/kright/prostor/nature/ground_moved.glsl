// A vertex with an odd number slides to its neighbour with an even one, and its height with it, till only the cells of the next size are left. All is counted from whole numbers of
// cells, so patches that share a vertex put it in the same place to the bit.
vec3 moved(VertexPoint at, GroundPaint own) {
  int level = clamp(int(round(log2(push.places.at[at.object].scale / (2.0 * groundFinest)))), 0, groundLevels - 1);
  float cell = 2.0 * groundTexel(level);
  ivec2 c = ivec2(round((vec2(at.origin.xz) + at.place.xz) / cell));
  ivec2 odd = c & 1;
  float height = heightOfTexel(own.view, c * 2, level);
  vec2 stand = vec2(c);
  if ((odd.x | odd.y) != 0) {
    float slide = groundSlide(own.view, groundDistance(own.view, stand * cell), level);
    float next = heightOfTexel(own.view, (c - odd) * 2, level);
    // `mix` by 1 may be off by a bit from its second value, and where the next patch begins that is a crack
    height = slide < 1.0 ? mix(height, next, slide) : next;
    stand -= vec2(odd) * slide;
  }
  return vec3(stand.x * cell - float(at.origin.x), height - float(at.origin.y), stand.y * cell - float(at.origin.z));
}
