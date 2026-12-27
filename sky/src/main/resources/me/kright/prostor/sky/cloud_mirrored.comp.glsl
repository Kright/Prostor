// gives: void main()
// takes: cloud_air, cloud_around, cloud_mirrored_push, cloud_ways, eye_tables, sky_numbers, table

// Near and far clouds in two pictures for surfaces of who is near clouds or over them: they read them as those of who is under them. One is of clouds alone, and its edge is
// the horizon and not the horizontal; the other is of what is under the horizon, with the ground, laid out as `skySeen`
vec4 cloudsOver(CloudsAround a, SkyData sky, vec2 at) {
  vec3 way = cloudWayOf(at * 2.0 - 1.0);
  float lift = sin(sky.eye.dip);
  vec3 direction = way * (way.y * lift + sqrt(1.0 - lift * lift * (1.0 - way.y * way.y))) - vec3(0.0, lift, 0.0);
  vec4 clouds = cloudsAround(a, sky.eye.planet, a.map.eye, direction, -1.0, 0.0);
  return vec4(clouds.rgb * push.scale, clouds.a);
}

vec4 cloudsUnder(CloudsAround a, SkyData sky, vec2 at) {
  float rows = float(skySeenSize.y / 2);
  float part = clamp((at.y * float(skySeenSize.y) - rows + 0.5) / (rows - 1.0), -1.0, -1e-4);
  float around = at.x - 0.5 / float(skySeenSize.x);
  float above = skyAboveOf(sky.eye, part);
  vec3 direction = skyDirection(sky.eye, around, above);
  vec4 clouds = cloudsAround(a, sky.eye.planet, a.map.eye, direction, -1.0, 0.0);
  vec3 nits = cloudGround(cloudAirOf(push.air, a.linear, sky.eye.scale), sky, SkyWay(around, above, part), direction.y);
  return vec4(max(nits * clouds.a + clouds.rgb, 0.0) * push.scale, 1.0);
}

void main() {
  ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
  CloudsAround a = push.around.at[0];
  SkyData sky = SkyDataRef(push.sky).at[0];
  vec2 at = (vec2(texel) + 0.5) / vec2(imageSize(storages[push.target]));
  imageStore(storages[push.target], texel, push.isUnder != 0 ? cloudsUnder(a, sky, at) : cloudsOver(a, sky, at));
}
