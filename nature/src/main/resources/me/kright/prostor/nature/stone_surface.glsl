// The picture of rock from three sides, by the place in the world: two stones of one shape are not alike. The colour of a vertex is how far it is over the ground. More moss in a wood.
Surface surface(SurfacePoint at, MaterialRow row, StoneOwn own) {
  Surface s = standardSurface(at, row);
  vec3 p = vec3(at.origin & 1023) + at.place;
  vec3 n = normalize(at.normal);
  vec3 share = pow(abs(n), vec3(4.0));
  share /= share.x + share.y + share.z;
  vec4 x = sampled(own.rockMap, p.zy / 2.0), y = sampled(own.rockMap, p.xz / 2.0), z = sampled(own.rockMap, p.xy / 2.0);
  vec4 seen = x * share.x + y * share.y + z * share.z;
  vec4 wide = sampled(own.rockMap, p.xz / 16.0);
  float sky = own.isShaded != 0 ? skyUnderCrowns(own.ground, vec2(at.origin.xz) + at.place.xz, float(at.origin.y) + at.place.y) : 1.0;
  float moss = smoothstep(0.62, 0.9, n.y + 0.5 * (1.0 - sky) + 0.9 * (wide.a - 0.5) + 0.5 * (seen.b - 0.4)) * smoothstep(1.0, 0.5, at.color.r);
  s.color = mix(own.rock * (0.25 + 1.1 * seen.a + 0.4 * wide.a), own.moss * (0.5 + seen.a), 0.8 * moss);
  // damp in the shade
  s.color *= mix(0.45, 1.0, sky);
  s.normal = normalize(n + 1.2 * (vec3(0.0, x.y - 0.5, x.x - 0.5) * share.x + vec3(y.x - 0.5, 0.0, y.y - 0.5) * share.y + vec3(z.x - 0.5, z.y - 0.5, 0.0) * share.z));
  s.occlusion = mix(0.35, 1.0, at.color.g) * mix(0.6, 1.0, smoothstep(0.1, 0.5, seen.b)) * sky;
  return s;
}
