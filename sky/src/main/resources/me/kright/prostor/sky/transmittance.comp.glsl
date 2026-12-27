// gives: void main()
// takes: air, air_tables, sky_numbers, table, transmittance_push
void main() {
  ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
  if (any(greaterThanEqual(texel, skyTransmittanceSize))) return;

  SkyPlanet p = push.planet.at[0];
  vec2 share = skyShare(texel, skyTransmittanceSize);
  float whole = sqrt(airHorizon2(p, p.airHeight));
  float horizon = share.y * whole;
  float height = horizon * horizon / (p.radius + sqrt(p.radius * p.radius + horizon * horizon));
  float metres = mix(p.airHeight - height, horizon + whole, share.x);
  float along = metres > 0.0 ? max((whole * whole - horizon * horizon - metres * metres) / (2.0 * metres), -horizon) : 0.0;
  float rise = along / (p.radius + height);

  AirMarch march = airMarch(p, height, rise, metres, 24, 24);
  vec3 depth = vec3(0.0);
  float from = 0.0;
  float heightFrom = height;
  for (int k = 1; k <= march.before + march.after; k++) {
    float to = airStep(march, k);
    float heightTo = airHeightAt(p, height, rise, to);
    depth += airExtinction(p, airBetween(p, heightFrom, heightTo)) * (to - from);
    from = to;
    heightFrom = heightTo;
  }
  imageStore(storages[push.target], texel, vec4(exp(-depth), 1.0));
}
