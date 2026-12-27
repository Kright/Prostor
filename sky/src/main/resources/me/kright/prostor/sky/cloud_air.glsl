// gives: struct CloudAir; CloudAir cloudAirOf(int air, int linear, float scale)
// gives: vec3 cloudAirAdded(CloudAir a, vec3 share, vec3 added); vec3 cloudGround(CloudAir a, SkyData sky, SkyWay way, float rise)
// takes: air, eye_tables, table

// The air and the ground under clouds. sun: how much of the sun is in the air; glow: cd/m2 that thick air has there besides; inSun, inShade: the light on level ground in the
// sun and in the shade of a cloud, over that under a clear sky; open: the share of the ground that is in the sun
struct CloudAir { vec3 glow; float sun; vec3 inSun; vec3 inShade; float open; };

CloudAir cloudAirOf(int air, int linear, float scale) {
  vec4 colors[3];
  for (int i = 0; i < 3; i++) colors[i] = texelFetch(sampler2D(textures[air], samplers[linear]), ivec2(i, 0), 0) / vec4(vec3(scale), 1.0);
  return CloudAir(colors[0].rgb, colors[0].a, colors[1].rgb, colors[2].rgb, colors[1].a);
}

// what the air adds, by that of a clear day; share: what it lets through
vec3 cloudAirAdded(CloudAir a, vec3 share, vec3 added) {
  return a.sun * added + (1.0 - share) * a.glow;
}

// the ground of the planet under the horizon with the air before it, cd/m2, by that of a clear day. Without spots of shadow, which are on what a world draws
vec3 cloudGround(CloudAir a, SkyData sky, SkyWay way, float rise) {
  SkyEye eye = sky.eye;
  vec3 share = exp(-airDepth(eye.planet, eye.height, rise, airEnd(eye.planet, eye.height, rise, way.above)));
  vec3 added = (1.0 - share) * skySeen(sky.seen, eye.linear, way, 0);
  vec3 ground = max(skySeen(sky.seen, eye.linear, way, 1) - added, 0.0) * mix(a.inShade, a.inSun, a.open);
  return cloudAirAdded(a, share, added / eye.scale) + ground / eye.scale;
}
