// gives: void main()
// takes: air, air_tables, ground_light_push, march, sky_numbers, table

// the light of the sky on the ground, once for every height of the sun
void main() {
  ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
  if (texel.x >= skyScatteredSize.x || texel.y > 0) return;

  SkyEye eye = push.eye.at[0];
  float sunRise = skyRiseOfShare(skyShare(texel, ivec2(skyScatteredSize.x, 1)).x);
  eye.bodies[0].towards = vec3(0.0, sunRise, sqrt(max(1.0 - sunRise * sunRise, 0.0)));

  const int side = 8;
  vec3 lux = vec3(0.0);
  for (int i = 0; i < side * side; i++) {
    // one quarter of the sky, for the other side of the sun is the same; the lowest directions stand closest
    float part = (float(i / side) + 0.5) / float(side);
    float elevation = 0.5 * skyPi * part * part;
    float turn = skyPi * (float(i % side) + 0.5) / float(side);
    vec3 direction = vec3(cos(elevation) * sin(turn), sin(elevation), cos(elevation) * cos(turn));
    SkyRay ray = skyRayOf(eye, direction, elevation + eye.dip);
    AirMarch march = airMarch(eye.planet, eye.height, ray.rise, ray.end, 0, 16);
    vec3 light = vec3(0.0);
    vec3 through = vec3(1.0);
    float from = 0.0;
    for (int k = 1; k <= march.after; k++) {
      float to = airStep(march, k);
      skyGather(eye, ray, from, to, light, through);
      from = to;
    }
    lux += light * direction.y * cos(elevation) * part;
  }
  // d(elevation) = pi * part * d(part)
  lux *= 2.0 * skyPi * skyPi / float(side * side);
  imageStore(storages[push.target], texel, vec4(lux * skyKept, 1.0));
}
