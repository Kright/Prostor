// gives: float lensArea(LampRow lamp, vec3 direction); float lensWidth(LampRow lamp)
// gives: float pointShare(float area, float metres, float angle, float lampPixels)
// takes: candela

const float lensPi = 3.14159265;

// m2 of what glows as an eye in this direction from the lamp sees it, a tenth of the most at least: a flat lens is not endlessly bright from its side
float lensArea(LampRow lamp, vec3 direction) {
  vec3 areas = lensAreas(lamp);
  return max(length(areas * inLamp(lamp, direction)), 0.1 * mostOf(areas));
}

// metres across a disc as large as the lens seen from where it is the largest
float lensWidth(LampRow lamp) { return 2.0 * sqrt(mostOf(lensAreas(lamp)) / lensPi); }

// The share of the light of a lamp that its point gives, the lens has the rest. A lens as many pixels across as `lampPixels`, or fewer, is a point
// alone; 0 for no points. area, metres, angle: of the lens, to it and of a pixel there
float pointShare(float area, float metres, float angle, float lampPixels) {
  if (lampPixels <= 0.0) return 0.0;
  float across = 2.0 * sqrt(area / (lensPi * angle)) / max(metres, 1e-9);
  return 1.0 - smoothstep(lampPixels, 2.0 * lampPixels, across);
}
