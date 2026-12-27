// gives: void main()
// takes: air, cloud_air_push, cloud_look, cloud_ways, eye_tables, sky_numbers, table

// `CloudAir`, by the small picture of the clouds. One group: each of its 64 threads sums a row of the picture, then the first three write
shared vec3 rowLux[64];
shared vec3 rowClearLux[64];
shared vec3 rowAround[64];

void main() {
  CloudField c = push.field.at[0];
  SkyData sky = SkyDataRef(c.sky).at[0];
  int row = int(gl_LocalInvocationIndex);
  // lux on level ground and the light of all directions, for one picture under clouds and one without
  vec3 lux = vec3(0.0);
  vec3 clearLux = vec3(0.0);
  vec3 around = vec3(0.0);
  for (int x = 0; x < 64; x++) {
    vec2 at = (vec2(x, row) + 0.5) / 64.0 * 2.0 - 1.0;
    vec3 direction = cloudWayOf(at);
    float solid = cloudSolid(at) * 4.0 / 4096.0;
    vec4 cloud = texelFetch(sampler2D(textures[push.raw], samplers[c.linear]), ivec2(x, row), 0);
    vec3 clear = skySeen(sky.seen, sky.eye.linear, skyWayTo(sky.eye, direction), 1) / sky.eye.scale;
    vec3 nits = clear * cloud.a + cloud.rgb / c.scale;
    lux += nits * (direction.y * solid);
    clearLux += clear * (direction.y * solid);
    around += nits * solid;
  }
  rowLux[row] = lux;
  rowClearLux[row] = clearLux;
  rowAround[row] = around;
  barrier();

  if (row >= cloudAirSize.x) return;

  lux = vec3(0.0);
  clearLux = vec3(0.0);
  around = vec3(0.0);
  for (int i = 0; i < 64; i++) {
    lux += rowLux[i];
    clearLux += rowClearLux[i];
    around += rowAround[i];
  }

  int last = textureQueryLevels(sampler2D(textures[push.shadow], samplers[c.linear])) - 1;
  float open = texelFetch(sampler2D(textures[push.shadow], samplers[c.linear]), ivec2(0), last).r / c.share;
  // the light of the moon comes while that of dusk is there
  float openInAir = mix(cloudOpenAtDusk(c.cover, c.thickness), open, c.share);
  // who rises through the layer comes out of the air under it
  float above = clamp((sky.eye.height - c.base) / c.thickness, 0.0, 1.0);
  vec3 direct = c.light * max(c.toLight.y, 0.0);
  float sun = mix(cloudSunInAir(openInAir, c.cover), 1.0, above);
  vec3 clear = max(clearLux + direct, vec3(1e-9));
  vec3 ground = sky.eye.planet.ground / skyPi * (lux + open * direct);
  vec4 value = vec4(lux / clear, 1.0);
  if (row == 0) value = vec4((1.0 - sun) * (around + 2.0 * skyPi * ground) / (4.0 * skyPi), sun);
  if (row == 1) value = vec4((lux + direct) / clear, open);
  imageStore(storages[push.target], ivec2(row, 0), value * vec4(vec3(c.scale), 1.0));
}
