// gives: void main()
// takes: air, air_tables, scattered_push, sky_numbers, table

// Light scattered twice and more, after Hillaire 2020: from what comes scattered once from all sides, evenly, and the share of it that is
// scattered again and again.
void main() {
  ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
  if (any(greaterThanEqual(texel, skyScatteredSize))) return;

  SkyPlanet p = push.planet.at[0];
  vec2 share = skyShare(texel, skyScatteredSize);
  float sunRise = skyRiseOfShare(share.x);
  float sunAside = sqrt(max(1.0 - sunRise * sunRise, 0.0));
  float height = clamp(share.y * share.y * share.y * p.airHeight, 0.5, p.airHeight - 1.0);
  float dip = airDip(p, height);

  // the other half of the directions is the same, seen in the mirror of the plane of the sun
  const int rises = 8;
  const int turns = 4;
  vec3 light = vec3(0.0);
  vec3 again = vec3(0.0);
  for (int i = 0; i < rises * turns; i++) {
    float rise = 1.0 - 2.0 * (float(i / turns) + 0.5) / float(rises);
    float turn = skyPi * (float(i % turns) + 0.5) / float(turns);
    float cosine = rise * sunRise + sqrt(1.0 - rise * rise) * cos(turn) * sunAside;
    float above = asin(rise) + dip;
    float end = airEnd(p, height, rise, above);
    AirMarch march = airMarch(p, height, rise, end, 8, 32);

    vec3 through = vec3(1.0);
    float from = 0.0;
    float heightFrom = height;
    for (int k = 1; k <= march.before + march.after; k++) {
      float to = airStep(march, k);
      float heightTo = airHeightAt(p, height, rise, to);
      float middle = 0.5 * (from + to);
      float heightThere = airHeightAt(p, height, rise, middle);
      float riseThere = airRiseAt(p, height, sunRise, middle, cosine, heightThere);
      vec4 means = airBetween(p, heightFrom, heightTo);
      vec3 extinction = airExtinction(p, means);
      vec3 scattered = through * airLit(extinction, to - from) * airScattering(p, means);
      vec3 sun = skyTransmittance(p, push.transmittance, push.linear, heightThere, riseThere) * airDiscAbove(p, heightThere, riseThere, p.sunRadius);
      light += scattered * sun / (4.0 * skyPi);
      again += scattered;
      through *= exp(-extinction * (to - from));
      from = to;
      heightFrom = heightTo;
    }
    if (above < 0.0) {
      float riseThere = airRiseAt(p, height, sunRise, end, cosine, 0.0);
      light += through * p.ground / skyPi * skySunOnGround(p, push.transmittance, push.linear, riseThere, p.sunRadius);
    }
  }
  float count = float(rises * turns);
  imageStore(storages[push.target], texel, vec4(light / count / max(1.0 - again / count, vec3(0.01)) * skyKept, 1.0));
}
