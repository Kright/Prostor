// gives: vec2 windAt(WindViewAt wind, vec2 p)

// Metres a second along x and z, now, at a place of the world: gusts of 25 to 90 m that go with the wind, from a quarter of it to nearly twice as much. Four sines, so a vertex can afford it.
// Each repeats after windPeriod, or `gone` could not begin anew.
vec2 windAt(WindViewAt wind, vec2 p) {
  vec2 mean = vec2(wind.at[0].x, wind.at[0].z);
  vec2 q = (p - vec2(wind.at[0].goneX, wind.at[0].goneZ)) * (6.28318531 / windPeriod);
  float wide = sin(dot(q, vec2(5.0, 3.0)) + 1.7 * sin(dot(q, vec2(-1.0, 2.0))));
  float middle = sin(dot(q, vec2(-4.0, 9.0)) + 1.3 * wide);
  float small = sin(dot(q, vec2(17.0, 11.0)) + 2.0 * middle);
  return mean * (1.0 + 0.35 * wide + 0.25 * middle + 0.15 * small) + vec2(-mean.y, mean.x) * 0.2 * middle;
}
