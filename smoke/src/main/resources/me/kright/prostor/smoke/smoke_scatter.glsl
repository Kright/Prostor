// gives: const float smokeForward; const float smokePi; float smokeLobe(float cosine, float forward); float smokeManyTimes(float shut, float depth)

// How smoke scatters: most of it goes on ahead, almost nothing is taken.
const float smokeForward = 0.62;
const float smokePi = 3.14159265;

// Henyey and Greenstein: of the light of one direction, the share a steradian once scattered, by the cosine between the ways of it before and after.
// forward: `smokeForward`, or less for the mean of many ways around one
float smokeLobe(float cosine, float forward) {
  float g = forward;
  return (1.0 - g * g) / (4.0 * smokePi * pow(max(1.0 + g * g - 2.0 * g * cosine, 1e-4), 1.5));
}

// The light of one direction that was scattered twice and more, of what came in, all around. `shut` is the share of the directions smoke is in, `depth` what
// is before the place on the way of the light. Fitted to a Monte Carlo of a ball 0.5 to 50 deep: 23 % rms.
float smokeManyTimes(float shut, float depth) {
  return 2.2 * pow(shut, 2.2) * pow(1.0 + 0.144 * (1.0 - smokeForward) * depth, -2.44);
}
