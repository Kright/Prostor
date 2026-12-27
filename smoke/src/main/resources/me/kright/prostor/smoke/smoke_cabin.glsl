// gives: vec2 cabinWay(SmokeCabin cabin, vec3 from, vec3 way); float cabinDepth(SmokeCabin cabin, vec3 place)

// from where to where a way goes through a cabin, metres; nowhere if the first is not less
vec2 cabinWay(SmokeCabin cabin, vec3 from, vec3 way) {
  vec3 to = cabin.center - from;
  vec3 middle = vec3(dot(to, cabin.right), dot(to, cabin.up), dot(to, cabin.ahead));
  vec3 along = vec3(dot(way, cabin.right), dot(way, cabin.up), dot(way, cabin.ahead));
  vec3 slower = 1.0 / mix(along, vec3(1e-6), lessThan(abs(along), vec3(1e-6)));
  vec3 half_ = vec3(cabin.halfWidth, cabin.halfHeight, cabin.halfLength) * abs(slower);
  vec3 comes = middle * slower - half_;
  vec3 goes = middle * slower + half_;
  return vec2(max(max(comes.x, comes.y), max(comes.z, 0.0)), min(min(goes.x, goes.y), goes.z));
}

// metres from a place inside to the nearest side, below 0 outside
float cabinDepth(SmokeCabin cabin, vec3 place) {
  vec3 to = place - cabin.center;
  vec3 aside = abs(vec3(dot(to, cabin.right), dot(to, cabin.up), dot(to, cabin.ahead)));
  return min(min(cabin.halfWidth - aside.x, cabin.halfHeight - aside.y), cabin.halfLength - aside.z);
}
