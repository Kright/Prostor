// gives: struct AirMarch; const float skyPi; const int skyLayers
// gives: AirMarch airMarch(SkyPlanet p, float height, float rise, float end, int before, int after); float airDip(SkyPlanet p, float height)
// gives: float airDiscAbove(SkyPlanet p, float height, float rise, float discRadius)
// gives: float airEnd(SkyPlanet p, float height, float rise, float above); float airHeightAt(SkyPlanet p, float height, float rise, float metres)
// gives: float airHorizon2(SkyPlanet p, float height); float airPhase(float forward, float cosine)
// gives: float airRiseAt(SkyPlanet p, float height, float rise, float metres, float cosine, float heightThere); float airStep(AirMarch m, int k)
// gives: vec3 airDepth(SkyPlanet p, float height, float rise, float metres); vec3 airExtinction(SkyPlanet p, vec4 means)
// gives: vec3 airLit(vec3 extinction, float metres); vec3 airScattering(SkyPlanet p, vec4 means); vec3 airTaken(vec3 depth)
// gives: vec4 airBetween(SkyPlanet p, float from, float to)

// The air of a SkyPlanet. Heights are metres above its ground; the rise of a ray is the sine of its angle over the horizontal at its
// start, rises of a sun are the same. All of it is written so that a float keeps centimetres of height.

const float skyPi = 3.14159265;
const int skyLayers = 3;

// the square of the way to the horizon
float airHorizon2(SkyPlanet p, float height) {
  return height * (2.0 * p.radius + height);
}

float airHeightAt(SkyPlanet p, float height, float rise, float metres) {
  float outside = airHorizon2(p, height) + metres * (metres + 2.0 * (p.radius + height) * rise);
  return max(outside, 0.0) / (sqrt(p.radius * p.radius + max(outside, 0.0)) + p.radius);
}

float airTent(SkyPlanet p, float height) {
  return max(1.0 - abs(height - p.ozoneMiddle) / p.ozoneHalfWidth, 0.0);
}

// all the ozone under a height
float airTentBelow(SkyPlanet p, float height) {
  float x = clamp((height - p.ozoneMiddle) / p.ozoneHalfWidth, -1.0, 1.0);
  return p.ozoneHalfWidth * (x < 0.0 ? 0.5 * (1.0 + x) * (1.0 + x) : 1.0 - 0.5 * (1.0 - x) * (1.0 - x));
}

// What there is of each layer on a way between two heights, in the mean, as a share of its density at the ground; w: ozone.
// Exact for a way whose height goes evenly, to 1e-5 where it hardly changes
vec4 airBetween(SkyPlanet p, float from, float to) {
  vec4 means;
  for (int i = 0; i < skyLayers; i++) {
    float atFrom = exp(-from / p.layers[i].scaleHeight);
    float atTo = exp(-to / p.layers[i].scaleHeight);
    float higher = (to - from) / p.layers[i].scaleHeight;
    means[i] = abs(higher) < 0.01 ? 0.5 * (atFrom + atTo) : (atFrom - atTo) / higher;
  }
  means.w = abs(to - from) < 50.0 ? airTent(p, 0.5 * (from + to)) : (airTentBelow(p, to) - airTentBelow(p, from)) / (to - from);
  return means;
}

vec3 airExtinction(SkyPlanet p, vec4 means) {
  vec3 sum = p.ozoneAbsorption * means.w;
  for (int i = 0; i < skyLayers; i++) sum += p.layers[i].extinction * means[i];
  return sum;
}

vec3 airScattering(SkyPlanet p, vec4 means) {
  vec3 sum = vec3(0.0);
  for (int i = 0; i < skyLayers; i++) sum += p.layers[i].scattering * means[i];
  return sum;
}

// 1 - exp(-depth) without the loss of small ones
vec3 airTaken(vec3 depth) {
  return mix(1.0 - exp(-depth), depth * (1.0 - depth * (0.5 - depth / 6.0)), lessThan(depth, vec3(0.02)));
}

// Of light that arises evenly along a way: how many metres of it come through to its beginning
vec3 airLit(vec3 extinction, float metres) {
  return mix(airTaken(extinction * metres) / max(extinction, vec3(1e-20)), vec3(metres), lessThan(extinction, vec3(1e-15)));
}

// the optical depth of a way, in two halves: 1.5 % off at 100 km along the ground
vec3 airDepth(SkyPlanet p, float height, float rise, float metres) {
  float middle = airHeightAt(p, height, rise, 0.5 * metres);
  float end = airHeightAt(p, height, rise, metres);
  return 0.5 * metres * airExtinction(p, airBetween(p, height, middle) + airBetween(p, middle, end));
}

// what the eye sees the horizon under, radians below the horizontal
float airDip(SkyPlanet p, float height) {
  return atan(sqrt(airHorizon2(p, height)), p.radius);
}

// metres to the ground for a ray under the horizon, to the end of the air for others; above: radians over the horizon
float airEnd(SkyPlanet p, float height, float rise, float above) {
  float horizon2 = airHorizon2(p, height);
  float along = (p.radius + height) * rise;
  if (above < 0.0) {
    float root = (p.radius + height) * sqrt(max(sin(-above) * sin(2.0 * airDip(p, height) - above), 0.0));
    return horizon2 / (root - along);
  }
  float outside = airHorizon2(p, p.airHeight) - horizon2;
  float root = sqrt(along * along + outside);
  return along > 0.0 ? outside / (along + root) : root - along;
}

// How a march along a ray is cut: `before` steps from the eye to the lowest place of the ray, `after` steps from there to its end. The
// shortest ones stand at the eye and at the lowest place, where the air is densest, and are the shorter the denser it is there
struct AirMarch { int before; int after; float lowest; float end; float unitAtEye; float unitAtLowest; };

float airMarchUnit(SkyPlanet p, float height) {
  return 1.0 / (2.0 * airExtinction(p, airBetween(p, height, height)).g + 1.0 / 4000.0);
}

AirMarch airMarch(SkyPlanet p, float height, float rise, float end, int before, int after) {
  float lowest = before > 0 ? clamp(-(p.radius + height) * rise, 0.0, end) : 0.0;
  return AirMarch(before, after, lowest, end, airMarchUnit(p, height), airMarchUnit(p, airHeightAt(p, height, rise, lowest)));
}

// metres at a share of a way whose steps grow evenly
float airStretched(float share, float unit, float metres) {
  return unit * (pow(1.0 + metres / unit, share) - 1.0);
}

// metres from the eye to the end of step k
float airStep(AirMarch m, int k) {
  int toMiddle = m.before / 2;
  if (k > m.before) return m.lowest + airStretched(float(k - m.before) / float(m.after), m.unitAtLowest, m.end - m.lowest);
  if (k <= toMiddle) return airStretched(float(k) / float(max(toMiddle, 1)), m.unitAtEye, 0.5 * m.lowest);
  return m.lowest - airStretched(float(m.before - k) / float(m.before - toMiddle), m.unitAtLowest, 0.5 * m.lowest);
}

// Cornette and Shanks 1992; of molecules, whose `forward` is 0, it is that of Rayleigh
float airPhase(float forward, float cosine) {
  float g2 = forward * forward;
  float turned = 1.0 + g2 - 2.0 * forward * cosine;
  return 3.0 / (8.0 * skyPi) * (1.0 - g2) * (1.0 + cosine * cosine) / ((2.0 + g2) * turned * sqrt(turned));
}

// how much of a disc stands above the horizon
float airDiscAbove(SkyPlanet p, float height, float rise, float discRadius) {
  float above = ((p.radius + height) * rise + sqrt(airHorizon2(p, height))) / p.radius;
  return smoothstep(-discRadius, discRadius, above);
}

// the rise of a sun seen from another place of a ray
float airRiseAt(SkyPlanet p, float height, float rise, float metres, float cosine, float heightThere) {
  return clamp(((p.radius + height) * rise + metres * cosine) / (p.radius + heightThere), -1.0, 1.0);
}
