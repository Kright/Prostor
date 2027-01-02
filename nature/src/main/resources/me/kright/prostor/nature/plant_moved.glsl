// how much of its way to the next version a corner has gone. The scene chooses by the same distance; before it does all is gone, and after that, and the band of a switch, it begins
float goneOver(PlantOwn own, ObjectPlace stand, vec3 foot, ivec3 origin, int version) {
  PlantsEyeView eye = own.from.at[0];
  vec3 middle = foot + turned(stand.rotor, own.ball * stand.scale);
  float away = max(distance(middle, nearOrigin(eye.metres, eye.inside, origin)) - own.ballRadius * stand.scale, 0.0);
  float error = away * eye.allowed / stand.scale;
  float from = version == 0 ? 0.4 * own.second : 1.12 * (version == 1 ? own.second : own.third);
  float to = 0.97 * (version == 0 ? own.second : version == 1 ? own.third : own.fourth);
  return clamp((error - from) / (to - from), 0.0, 1.0);
}

vec3 moved(inout VertexPoint at, PlantOwn own) {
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

  vec3 inPlant = at.place - foot;
  if (own.isFollowed != 0) {
    int version;
    vec3 way = plantWay(at.uv, version) * (at.uv.y > leavesFrom ? own.ofLeaves : own.ofWood);
    inPlant += turned(stand.rotor, way * stand.scale) * goneOver(own, stand, foot, at.origin, version);
  }
  vec3 to = foot + inPlant * size;
  if (own.isBlown != 0) {
    vec2 wind = windAt(own.wind, p);
    float seconds = own.wind.at[0].seconds;
    float phase = dot(p, vec2(0.37, 0.23));
    float height = max(to.y - foot.y, 0.0);
    to.xz += wind * (0.75 + 0.25 * sin(1.3 * seconds + phase)) * 0.0004 * height * height;
    if (at.uv.y > leavesFrom) {
      float tip = (at.uv.y - leavesFrom) / (1.0 - leavesFrom);
      vec3 seed = inPlant * 2.1 + phase;
      to += (0.25 + 0.75 * tip) * 0.006 * length(wind) * vec3(sin(5.1 * seconds + seed.x + seed.y), 0.8 * sin(6.3 * seconds + seed.z), sin(4.3 * seconds + seed.y - seed.x));
    }
  }
  return to;
}
