// gives: const float cloudAround; const float cloudDense; const float cloudForgets; const float cloudReach; const float cloudReflects
// gives: float cloudDepthBelow(float cover, float met); float cloudOpenAtDusk(float cover, float thickness)
// gives: float cloudEroded(float first, float second, float third); float cloudFloor(float cover, float eroded); float cloudFull(float cover)
// gives: float cloudHighDepth(vec4 map, float cover); float cloudLeast(float cover); float cloudOtherDepth(float cover); float cloudRagged(float share); float cloudSunInAir(float open, float cover)
// gives: float cloudUneven(float first, float second); vec3 cloudHighSource(vec3 sun, vec3 sky, vec3 ground, float cosine)
// gives: vec3 cloudSource(vec3 sun, vec3 sky, vec3 ground, float cosine, float toSun, float often, float toTop, float toBase, float share)

// The numbers of how clouds look: their shape and what they make of light. What a program changes while it runs is in `Clouds`

const float cloudReach = 1000.0;                    // metres in which the field of the map goes from 0 to 1, in the mean: longer, and edges are flatter
const float cloudDense = 0.05;                      // of light lost in a metre inside: less, and edges are softer, bases brighter
const float cloudAround = 300.0;                    // metres in which the cloud around an eye goes over into others: they are as they are from outside
const float cloudForgets = 5.7;                     // the optical depth after which light scattered often forgets its way, g / (1 - g) of a g of 0.85
const float cloudReflects = 0.7;                    // of the light on a closed cover: more, and light under it is bluer

// Where the field is over it there is a cloud: lower, and there are more of them. A cover of 1 closes the last holes
float cloudLeast(float cover) {
  return 1.0 - cover - 0.6 * smoothstep(0.85, 1.0, cover);
}

// The field a cloud needs to reach its full height: more, and tops are peaks; less, and they are one plane. More of it under a covered sky
float cloudFull(float cover) {
  return max(0.42, 0.85 * cover);
}

// How much of the field billows take away: more, and clouds are more ragged and smaller. share: of the height; 0.45 of it at the base, which is flat
float cloudRagged(float share) {
  return 0.4 * mix(0.45, 1.0, clamp(share / 0.3, 0.0, 1.0));
}

// Billows some 430, 100 and 24 m wide: a larger share makes that size stand out. Each is 1 in the middle of a ball
float cloudEroded(float first, float second, float third) {
  return 0.75 * (1.0 - first) + 0.32 * (1.0 - second) + 0.16 * (0.58 - third);
}

// The optical depth of one of the clouds that are met far on the way to the sun: more, and clouds are darker by a low sun. Light goes by the edges of single ones, and
// through 1500 m of a closed cover
float cloudOtherDepth(float cover) {
  return mix(20.0, 1500.0 * cloudDense, smoothstep(0.5, 1.0, cover));
}

// The optical depth of `met` of them, in the mean, for a sun under the horizon, whose light goes along the bases: a part of it meets none, so the red of a base goes over
// into the grey of its sides within some 100 m and not at one height
float cloudDepthBelow(float cover, float met) {
  float free = exp(-met);
  float left = free + (1.0 - free) / (1.0 + 0.11 * cloudOtherDepth(cover) * met);
  return (1.0 / left - 1.0) / 0.11;
}

// Metres a base stands over its height: more, and it is less even
float cloudFloor(float cover, float eroded) {
  return mix(45.0, 130.0, smoothstep(0.5, 1.0, cover)) * eroded;
}

// Of the thin layer, straight up: 0.55 is how thick it is, `patches` where there is some, 4 how fast it ends there: more, and it is cut out of paper, for a low sun shows a
// hundredth of it. 2 is how sharp its streaks are, by 3 more where it is thin, so it ends in streaks. The map: streaks in y, patches in z
float cloudHighDepth(vec4 map, float cover) {
  float patches = 1.0 / (1.0 + exp(-4.0 * (map.z * 1.6 + 1.6 * cover - 1.05)));
  return 0.55 * cover * patches * pow(clamp(map.y * 0.9 + 0.15 + 0.4 * cover, 0.0, 1.5), 2.0 + 3.0 * (1.0 - patches));
}

// How dense a place is to who is inside a cloud, by its billows 430 and 100 m wide, 0.83 in the mean: more of them, and what is near fades and comes back more
float cloudUneven(float first, float second) {
  return clamp(0.8 + 2.5 * (first - 0.7) + 4.0 * (second - 0.7), 0.15, 1.7);
}

// of Henyey and Greenstein
float cloudLobe(float g, float cosine) {
  float turned = 1.0 + g * g - 2.0 * g * cosine;
  return (1.0 - g * g) / (4.0 * 3.14159265 * turned * sqrt(turned));
}

// What a place inside gives to the eye for all the light it takes from it. sun: lux; sky, ground: cd/m2 of what is above and below; toSun, toTop, toBase: optical
// depths; share: of the height of the cloud there. Light scattered once and a few times goes on ahead; that of many times fades as 1 / depth, by the two streams of a
// slab, and there is little of it in what is thin. often: the depth to the sun for that light
vec3 cloudSource(vec3 sun, vec3 sky, vec3 ground, float cosine, float toSun, float often, float toTop, float toBase, float share) {
  // the bright edge of a cloud before the sun
  float once = 0.75 * cloudLobe(0.86, cosine) + 0.25 * cloudLobe(0.3, cosine);
  // the glow of what is thin around it
  float few = 0.6 * cloudLobe(0.45, cosine) + 0.4 * cloudLobe(0.0, cosine);
  // white tops, by 4; dark bases, by 0.11; dark edges on the side of the sun, by 0.35
  float many = 4.0 / (1.0 + 0.11 * often) * mix(0.35, 1.0, 1.0 - exp(-0.02 * (toTop + toBase) - 0.4 * often)) * cloudLobe(0.0, cosine);
  // the sky makes shadows blue, 0.45 at a base and 1.1 at a top; the ground makes bases bright
  return sun * (once * exp(-toSun) + 0.5 * few * exp(-0.3 * toSun) + many * (1.0 - 0.5 * exp(-0.5 * toSun)))
    + sky * (0.45 + 0.65 * share) / (1.0 + 0.035 * toTop)
    + ground * 0.5 * (1.0 - share) / (1.0 + 0.04 * toBase);
}

// the same of the thin layer: the first lobe is its glow around the sun
vec3 cloudHighSource(vec3 sun, vec3 sky, vec3 ground, float cosine) {
  return sun * (0.66 * cloudLobe(0.8, cosine) + 0.54 * cloudLobe(0.1, cosine)) + sky * 0.6 + ground * 0.3;
}

// How much of the sun is in the air under the clouds, for the haze is lit from beyond their edges too. open: the share of the ground in the sun
float cloudSunInAir(float open, float cover) {
  return max(open, 0.7 * (1.0 - smoothstep(0.2, 0.95, cover)));
}

// `open` for a sun at the horizon and under it, as shadows of 1.7 degrees have it in the mean, to 0.07
float cloudOpenAtDusk(float cover, float thickness) {
  return exp(-9.0 * max(cover - 0.08, 0.0) * pow(thickness / 700.0, 0.8));
}
