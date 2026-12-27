// gives: float twinkleSwing(AirBend air, float height, float sine); vec3 starTwinkle(float swing, float parted, int star, uint time)

// How the light of a star swings after its way through the air, as a display can show it: averaged over 1/60 s. The numbers and where they are from: DESIGN.md.

// e^(x²)·erfc(x), x >= 0
float erfcScaled(float x) {
  return 1.1284 / (x + sqrt(x * x + 1.2732));
}

// the standard deviation of the light, a share of it, seen `sine` over the horizontal by an eye at a height; with no break at the horizontal, and down to the horizon
float twinkleSwing(AirBend air, float height, float sine) {
  const float scale = 4500.0;                                   // over so many metres the turbulence is e times weaker
  float radius = air.radius * 7.0 / 6.0;                        // over which a ray that the air bends is straight
  float wide = sqrt(2.0 * radius * scale);                      // of a layer, along a ray that is level in it
  float x = sine * (radius + height) / wide;
  float aside = abs(x);
  // what lies on the way, and how far it lies in the mean
  float amount = erfcScaled(aside) * exp(-height / scale);
  float metres = wide / (2.0 * aside + 1.7725);
  if (x < 0.0) {
    // through the lowest place and up again: twice what is over it, less what is over the eye
    float overLowest = height * (1.0 + 0.5 * height / radius) / scale - x * x;
    amount = 2.0 * exp(-max(overLowest, 0.0)) - amount;
    metres += wide * aside;
  }
  float weak = 3.4e-8 * wide * amount * pow(metres, 5.0 / 6.0) * air.strength * air.strength;
  float strong = pow(weak, 4.0 / 3.0);
  return 0.39 * sqrt(strong / (1.0 + strong));
}

uint nextNoise(uint seed) {
  uint word = seed * 747796405u + 2891336453u;
  word = ((word >> ((word >> 28u) + 4u)) ^ word) * 277803737u;
  return (word >> 22u) ^ word;
}

// What the light is times, 1 in the mean.
// parted: by how much the air parts red and blue there, radians of the way of light: they do not swing together
// time: 2^32 are 256 seconds, after which all begins anew; so its fineness is the same after any time
vec3 starTwinkle(float swing, float parted, int star, uint time) {
  const int waves = 6;
  const float turn = 6.2831853 / 4294967296.0;
  uint seed = nextNoise(uint(star));
  vec3 sum = vec3(0.0);
  for (int i = 0; i < waves; i++) {
    // each has a sixth of the spectrum, up to 28 Hz: a display of 60 frames shows them all
    float place = (float(i) + float(seed >> 16) / 65536.0) / float(waves);
    uint times = uint(256.0 * (19.5 * place + 9.0 * pow(place, 4.0))) + 1u;
    float apart = (float(seed & 0xffffu) / 32768.0 - 1.0) * 5000.0 * parted;
    seed = nextNoise(seed);
    sum += sin(float(times * time + seed) * turn + apart * vec3(0.333, 0.0, -0.667));
    seed = nextNoise(seed);
  }
  return exp(swing * sqrt(2.0 / float(waves)) * sum - 0.5 * swing * swing);
}
