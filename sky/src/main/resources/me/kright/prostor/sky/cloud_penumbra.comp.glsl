// gives: void main()
// takes: cloud_penumbra_push, cloud_ways, sky_numbers, table

// horizontal metres on the way to the light, from the level of the sea to the middle of the layer
float metresAt(CloudField c, SkyPlanet planet, float rise) {
  return cloudWayTo(planet, 0.0, rise, c.base + 0.25 * c.thickness) * sqrt(1.0 - rise * rise);
}

// The shadow of clouds as the disc of the light makes it, not a point: each strip of the disc, from its upper rim to the lower one, throws the map elsewhere along the way
// of the light, and a strip is as wide across it as its chord. By a high sun that is less than a texel, and the map stays as it is
void main() {
  ivec2 texel = ivec2(gl_GlobalInvocationID.xy) + ivec2(0, push.firstRow);
  CloudField c = push.field.at[0];
  SkyPlanet planet = SkyDataRef(c.sky).at[0].eye.planet;
  // as the map is read
  float rise = clamp(c.toLight.y, 0.02, 1.0);
  float halfDisc = push.radius * sqrt(1.0 - rise * rise);
  float middle = metresAt(c, planet, rise);
  float metresLong = metresAt(c, planet, rise - halfDisc) - metresAt(c, planet, min(rise + halfDisc, 1.0));
  float side = float(imageSize(storages[push.target]).x);
  float texelMetres = cloudTile / side;
  if (metresLong <= texelMetres) {
    imageStore(storages[push.target], texel, texelFetch(sampler2D(textures[push.shadow], samplers[c.repeating]), texel, 0));
    return;
  }

  const int strips = 32;
  // a texel is that wide already
  float wider = sqrt(1.0 - texelMetres * texelMetres / (metresLong * metresLong));
  float metresAcross = 2.0 * push.radius * middle;
  float lod = max(log2(wider * max(0.6 * metresAcross, metresLong / float(strips)) / texelMetres), 0.0);
  vec2 place = (vec2(texel) + 0.5) / side;
  vec2 aside = normalize(c.toLight.xz + 1e-6) / cloudTile;
  float weights = 0.0;
  float open = 0.0;
  float shaded = 0.0;
  vec2 heights = vec2(0.0);
  for (int i = 0; i < strips; i++) {
    float up = (float(i) + 0.5) / float(strips) * 2.0 - 1.0;
    float chord = sqrt(1.0 - up * up);
    float metres = metresAt(c, planet, min(rise + up * halfDisc, 1.0)) - middle;
    vec2 seen = textureLod(sampler2D(textures[push.shadow], samplers[c.repeating]), place + aside * (wider * metres), lod).rg;
    weights += chord;
    open += chord * seen.r;
    // clouds stand as high as those that shade
    float shade = chord * max(c.share - seen.r, 0.0);
    shaded += shade;
    heights += vec2(shade, chord) * seen.g;
  }
  imageStore(storages[push.target], texel, vec4(open / weights, shaded > 1e-3 ? heights.x / shaded : heights.y / weights, 0.0, 0.0));
}
