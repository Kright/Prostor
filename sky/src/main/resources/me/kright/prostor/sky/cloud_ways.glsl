// gives: vec2 cloudPlace(vec3 direction); float cloudSolid(vec2 at); float cloudWayTo(SkyPlanet p, float height, float rise, float to); vec3 cloudWayOf(vec2 at)
// takes: air

// The upper half of directions on a square: an octahedron whose edge is the horizon and whose middle the zenith, with rows twice as close at the horizon.

// at: -1..1
vec3 cloudWayOf(vec2 at) {
  at *= 1.5 - 0.5 * max(abs(at.x), abs(at.y));
  vec2 flat_ = vec2(at.x + at.y, at.x - at.y) * 0.5;
  return normalize(vec3(flat_.x, 1.0 - abs(flat_.x) - abs(flat_.y), flat_.y));
}

// back, 0..1; what is under the horizon goes to the edge; of any length
vec2 cloudPlace(vec3 direction) {
  vec2 flat_ = direction.xz / (abs(direction.x) + max(direction.y, 0.0) + abs(direction.z));
  vec2 at = vec2(flat_.x + flat_.y, flat_.x - flat_.y);
  float most = max(abs(at.x), abs(at.y));
  return at * (1.0 / (1.5 + sqrt(2.25 - 2.0 * most))) + 0.5;
}

// steradians for a unit of the square of -1..1
float cloudSolid(vec2 at) {
  float most = max(abs(at.x), abs(at.y));
  vec2 even = at * (1.5 - 0.5 * most);
  vec2 flat_ = vec2(even.x + even.y, even.x - even.y) * 0.5;
  float metres = length(vec3(flat_, 1.0 - abs(flat_.x) - abs(flat_.y)));
  return 0.5 * (1.5 - 0.5 * most) * (1.5 - most) / (metres * metres * metres);
}

// metres along a ray to a height over the ball
float cloudWayTo(SkyPlanet p, float height, float rise, float to) {
  float along = (p.radius + height) * rise;
  float higher = airHorizon2(p, to) - airHorizon2(p, height);
  float root = sqrt(max(along * along + higher, 0.0));
  return higher >= 0.0 ? higher / (along + root) : root - along;
}
