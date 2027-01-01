// A river in a town: dark, slow, with small waves that go with the wind; those finer than a pixel widen what it mirrors.

Surface surface(SurfacePoint at, MaterialRow row, RiverOwn own) {
  bool isMoving = own.moves > 0.5;
  vec2 p = vec2(at.origin.xz % 1024) + at.place.xz;
  float seconds = 0.0;
  vec2 blow = vec2(0.6, 0.3);
  if (isMoving) {
    WindViewAt wind = own.wind;
    seconds = wind.at[0].seconds;
    blow = normalize(vec2(wind.at[0].x, wind.at[0].z) + 1e-3);
  }
  RiverWaves waves = riverWaves(own.noise, p, blow, seconds);

  Surface s = standardSurface(at, row);
  s.color = row.baseColor * waves.light;
  s.normal = normalize(vec3(-waves.lean.x, 1.0, -waves.lean.y));
  s.roughness = clamp(sqrt(sqrt(waves.spread)), 0.05, 0.5);
  if (isMoving) {
    LevelViewAt views = own.level;
    // it is gone before the mirror is put out, or all banks would leave the water in one frame
    float share = 1.0 - smoothstep(mirrorFadesFrom, mirrorHighest, views.at[0].eye.y - at.place.y);
    vec4 shore = share * levelMirrored(views, at.place, at.toEye, s.normal, sqrt(waves.spread));
    if (shore.a > 0.0) {
      float mirrors = reflectorOf(s.color, 0.0, s.specular, s.roughness, s.normal, at.toEye).lobe.r;
      s.emission = mirrors * shore.rgb;
      s.color *= 1.0 - mirrors * shore.a;
      s.specular *= 1.0 - shore.a;
    }
  }
  return s;
}
