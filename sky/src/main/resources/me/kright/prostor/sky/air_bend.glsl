// gives: vec3 airBent(AirBend air, vec3 direction); vec3 airUnbent(AirBend air, vec3 direction)

// How the air lifts what an eye sees low: see AirBend.

float airBendOver(AirBend air, float angle, float height) {
  float over = degrees(angle);
  float minutes = max(1.0 / tan(radians(over + 7.31 / (over + 4.4))), 0.0);
  return air.strength * exp(-height / air.scaleHeight) * radians(minutes / 60.0);
}

// of a ray that comes from `seen` radians over the horizontal
float airBend(AirBend air, float seen) {
  if (seen >= 0.0) return airBendOver(air, seen, air.height);

  float sine = sin(0.5 * seen);
  float lowest = max(air.height - (air.radius + air.height) * 2.0 * sine * sine, 0.0);
  return 2.0 * airBendOver(air, 0.0, lowest) - airBendOver(air, -seen, air.height);
}

vec3 airLifted(vec3 direction, float by) {
  float aside = max(length(direction.xz), 1e-6);
  vec3 up = vec3(-direction.xz * (direction.y / aside), aside).xzy;
  return normalize(direction * cos(by) + up * sin(by));
}

// where something stands that is seen in a direction
vec3 airUnbent(AirBend air, vec3 direction) {
  return airLifted(direction, -airBend(air, atan(direction.y, length(direction.xz))));
}

// where something is seen that stands in a direction; what is under the horizon stays there
vec3 airBent(AirBend air, vec3 direction) {
  float stands = atan(direction.y, length(direction.xz));
  float horizon = -atan(sqrt(air.height * (2.0 * air.radius + air.height)), air.radius);
  float seen = max(stands, horizon);
  // by Newton
  for (int i = 0; i < 4; i++) {
    float bend = airBend(air, seen);
    float slope = 1.0 - (airBend(air, seen + 1e-3) - bend) / 1e-3;
    seen = max(seen - (seen - bend - stands) / slope, horizon - 0.01);
  }
  return airLifted(direction, seen - stands);
}
