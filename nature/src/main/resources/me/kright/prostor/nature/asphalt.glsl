// gives: vec2 turnedBack(vec2 lean); float stripShare(float far, float half_, float width)
// gives: vec3 asphaltColor(vec3 asphalt, vec4 soil, GroundNoise noise, float across, float half_, float lineWidth, float isFine)
// takes: nature_kinds
// Asphalt of the ground and of the decks of bridges: one function of the place in the world, so grain and lines go on from one to the other.

vec2 turnedBack(vec2 lean) { return vec2(0.83 * lean.x + 0.56 * lean.y, 0.83 * lean.y - 0.56 * lean.x); }

// the share of a pixel of this width that a strip takes; far: metres from its middle
float stripShare(float far, float half_, float width) {
  return clamp((min(far + 0.5 * width, half_) - max(far - 0.5 * width, -half_)) / width, 0.0, 1.0);
}

const float asphaltRoughness = 0.85;
const float asphaltRelief = 0.68;

// soil: its picture there; across: metres from the middle; lineWidth: metres of a pixel, 0 for a road without lines; isFine: 0 where a pixel is some metres wide
vec3 asphaltColor(vec3 asphalt, vec4 soil, GroundNoise noise, float across, float half_, float lineWidth, float isFine) {
  vec3 color = asphalt * (0.75 + 0.5 * soil.a) * mix(0.85, 1.1, noise.middle.g);
  if (lineWidth > 0.0) {
    float line = stripShare(across, 0.06, lineWidth) + stripShare(across - half_ + 0.3, 0.06, lineWidth);
    color = mix(color, vec3(0.55), min(line, 1.0) * (0.75 + 0.25 * noise.fine.b) * isFine);
  }
  return color;
}
