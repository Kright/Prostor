vec3 moved(VertexPoint at, PlantOwn own) {
  ObjectPlace stand = push.places.at[at.object];
  vec3 foot = nearOrigin(stand.metres, stand.inside, at.origin);
  vec2 p = vec2(at.origin.xz) + foot.xz;
  float size = own.isThinned != 0 ? sizeAfar(own.eye, p, stand.scale) : 1.0;

  if (at.uv.y < viewsTo) {
    // the second picture, across the first, is for rays alone: they do not know of this turn
    if (at.uv.x > 1.5 / viewColumns) return foot;
    float scale = size * stand.scale;
    vec3 middle = foot + vec3(0.0, own.middle * scale, 0.0);
    vec3 toEye = towardsViewer(middle);
    // away from a light, or half of what the eye sees would lie in the shadow of the other half
    if (push.views.at[gl_ViewIndex].near <= 0.0) middle -= toEye * own.halfWidth * scale;
    vec3 right = normalize(cross(vec3(0.0, 1.0, 0.0), toEye) + vec3(1e-5, 0.0, 0.0));
    vec3 up = cross(toEye, right);
    float aside = at.uv.x > 0.5 / viewColumns ? 1.0 : -1.0;
    float above = at.uv.y > 0.5 * viewsTo / viewRows ? -1.0 : 1.0;
    return middle + (right * aside * own.halfWidth + up * above * own.halfHeight) * scale;
  }

  vec3 to = foot + (at.place - foot) * size;
  if (own.isBlown != 0) {
    vec2 wind = windAt(own.wind, p);
    float seconds = own.wind.at[0].seconds;
    float phase = dot(p, vec2(0.37, 0.23));
    float height = max(to.y - foot.y, 0.0);
    to.xz += wind * (0.75 + 0.25 * sin(1.3 * seconds + phase)) * 0.0004 * height * height;
    if (at.uv.y > leavesFrom) {
      float tip = (at.uv.y - leavesFrom) / (1.0 - leavesFrom);
      vec3 seed = at.place * 2.1 + phase;
      to += (0.25 + 0.75 * tip) * 0.006 * length(wind) * vec3(sin(5.1 * seconds + seed.x + seed.y), 0.8 * sin(6.3 * seconds + seed.z), sin(4.3 * seconds + seed.y - seed.x));
    }
  }
  return to;
}
