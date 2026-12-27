// gives: void main()
// takes: cloud_air, cloud_around, cloud_march, cloud_near_push, cloud_ways, eye_slices, sky_numbers, table

// Near clouds with the air before them, by direction and distance: a march that leaves at the end of each slice what it has met
void main() {
  ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
  CloudField c = push.field.at[0];
  CloudsLeftOut a = push.left.at[0];
  bool isSphere = push.isSphere != 0;
  ivec2 tile = isSphere ? cloudSphereSize : ivec2(a.map.width, a.map.height) / 2;
  bool isStored = isSphere || ((texel.x & 1) == 0 && (texel.y & 1) == 0);
  ivec2 stored = isSphere ? texel : texel / 2;
  vec3 direction;
  float wide;
  if (isSphere) {
    direction = cloudWayOf((vec2(texel.x, texel.y % cloudSphereSide) + 0.5) / float(cloudSphereSide) * 2.0 - 1.0);
    if (texel.y >= cloudSphereSide) direction.y = -direction.y;
    wide = 2.0 / float(cloudSphereSide);
  } else {
    direction = sliceWay(a.map, vec2(texel) + 0.5);
    wide = a.map.texel;
  }

  SkyEye eye = SkyDataRef(c.sky).at[0].eye;
  vec2 span = cloudSpan(c, eye.planet, max(eye.originHeight + c.from.y, 0.5), direction.y);
  float far = min(span.y, a.reach);
  vec4 before = vec4(0.0, 0.0, 0.0, 1.0);
  int now = 0;
  if (span.x < far) {
    // the air of the first kilometres is even enough for one number
    const float some = 1500.0;
    CloudAir air = cloudAirOf(push.air, c.linear, c.scale);
    vec3 added;
    vec3 share = clear_airShare(c.sky, c.from, c.from + direction * some, added);
    vec3 thins = log(max(share, 1e-6)) / some;
    vec3 haze = cloudAirAdded(air, share, added) / max(1.0 - share, 1e-6);

    CloudRay ray = cloudRay(c, direction, span.x, wide);
    CloudMarch m = cloudMarchFrom(c, ray, span.x);
    float ends = sliceBegins(a.map, 1.0);
    vec3 light = vec3(0.0);
    for (int i = 0; i < push.steps && m.t < far && m.seen.through > 0.0; i++) {
      vec3 place = c.from + direction * m.t;
      float ofFar = mix(cloudFarShare(a.reachOfFirst, length(place + a.toFirst)), cloudFarShare(a.reachOfSecond, length(place + a.toSecond)), a.share);
      float from = m.t;
      vec3 lit = m.seen.light;
      cloudStep(c, ray, max(m.t / push.fineness, push.longStep), 1.0 - ofFar, m);
      vec4 after = before;
      if (m.seen.through < before.a) {
        vec3 passed = exp(thins * m.t);
        after = vec4(before.rgb + (m.seen.light - lit) * passed + (before.a - m.seen.through) * (1.0 - passed) * haze, m.seen.through);
      }
      while (now < a.map.slices && ends <= m.t) {
        if (isStored) imageStore(storages[push.volume], sliceTexel(tile, stored, now), mix(before, after, clamp((ends - from) / (m.t - from), 0.0, 1.0)) * vec4(vec3(c.scale), 1.0));
        now++;
        ends = sliceBegins(a.map, float(now + 1));
      }
      before = after;
    }
  }
  before.rgb *= c.scale;
  if (isStored) for (; now < a.map.slices; now++) imageStore(storages[push.volume], sliceTexel(tile, stored, now), before);
  if (!isSphere) imageStore(storages[push.whole], texel, before);
}
