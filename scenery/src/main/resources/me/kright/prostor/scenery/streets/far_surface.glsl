// The ground of a cell from kilometres away: a picture of it from above, in whose alpha is what of it is dry.

Surface surface(SurfacePoint at, MaterialRow row, FarOwn own) {
  Surface s = standardSurface(at, row);
  vec4 seen = sampled(own.picture, at.uv);
  float dry = smoothstep(0.35, 0.65, seen.a);
  // the same waves as on water that stands still beside it
  RiverWaves waves = riverWaves(own.noise, vec2(at.origin.xz % 1024) + at.place.xz, vec2(0.6, 0.3), 0.0);
  s.color = mix(row.baseColor * waves.light, seen.rgb, dry);
  s.normal = normalize(mix(vec3(-waves.lean.x, 1.0, -waves.lean.y), at.normal, dry));
  s.roughness = mix(clamp(sqrt(sqrt(waves.spread)), 0.05, 0.5), 0.92, dry);
  return s;
}
