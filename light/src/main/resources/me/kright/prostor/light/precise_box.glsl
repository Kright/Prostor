// gives: vec3 inPlanes(vec4 x, vec4 y, vec4 z, vec3 place); float shareInBox(vec4 x, vec4 y, vec4 z, vec3 halfSize, vec3 place)
vec3 inPlanes(vec4 x, vec4 y, vec4 z, vec3 place) {
  vec4 whole = vec4(place, 1.0);
  return vec3(dot(x, whole), dot(y, whole), dot(z, whole));
}

// how much of a place is by the map of a box: over the first 5 cm it takes over
float shareInBox(vec4 x, vec4 y, vec4 z, vec3 halfSize, vec3 place) {
  vec3 deep = halfSize - abs(inPlanes(x, y, z, place));
  return clamp(20.0 * min(min(deep.x, deep.y), deep.z), 0.0, 1.0);
}
