// what a plant has of the place where it stands: spots of 60 to 150 m, yellower and bluer
vec3 plantTint(vec2 p) {
  float spot = 0.5 + 0.25 * sin(p.x * 0.043 + 1.7 * sin(p.y * 0.031)) + 0.25 * sin(p.y * 0.071 + 1.3 * sin(p.x * 0.059));
  return mix(vec3(0.86, 0.95, 0.95), vec3(1.14, 1.05, 0.90), spot);
}

vec4 plantView(int map, int mapSampler, vec2 inside, vec2 cell, vec2 dx, vec2 dy) {
  vec2 uv = vec2((cell.x + inside.x) / viewColumns, viewsTo * (cell.y + inside.y) / viewRows);
  return textureGrad(sampler2D(textures[nonuniformEXT(map)], samplers[nonuniformEXT(mapSampler)]), uv, dx, dy);
}

// the whole plant, far away: of its pictures those that are nearest to where the eye is
Surface farPlant(SurfacePoint at, MaterialRow row, PlantOwn own) {
  vec2 inside = vec2(at.uv.x * viewColumns, at.uv.y / viewsTo * viewRows);
  vec2 dx = dFdx(at.uv), dy = dFdy(at.uv);
  vec3 toEye = towardsViewer(at.place);
  vec3 front = normalize(passed.normal);
  float turn = atan(dot(toEye, vec3(front.z, 0.0, -front.x)), dot(toEye, front)) / 6.2831853 * viewColumns;
  turn = turn < 0.0 ? turn + viewColumns : turn;
  float rise = clamp(asin(clamp(toEye.y, -1.0, 1.0)) / viewRise, 0.0, viewRows - 1.0);
  vec2 first = vec2(floor(turn), min(floor(rise), viewRows - 2.0));
  // one gives way to the next quickly, or both are seen
  vec2 share = smoothstep(0.35, 0.65, vec2(turn, rise) - first);
  // beside each picture lies another
  vec2 border = min(inside, 1.0 - inside);
  float within = clamp(min(border.x, border.y) * 50.0, 0.0, 1.0);
  vec4 color = vec4(0.0);
  vec2 lean = vec2(0.0);
  for (int i = 0; i < 4; i++) {
    vec2 next = vec2(i & 1, i >> 1);
    vec2 weights = mix(1.0 - share, share, next);
    float weight = weights.x * weights.y;
    if (weight <= 0.0) continue;
    vec2 cell = vec2(mod(first.x + next.x, viewColumns), first.y + next.y);
    vec4 seen = plantView(row.baseColorMap, baseColorSamplerOf(row), inside, cell, dx, dy);
    color += weight * vec4(seen.rgb * seen.a, seen.a);
    lean += weight * seen.a * (plantView(row.normalMap, normalSamplerOf(row), inside, cell, dx, dy).xy * 2.0 - 1.0);
  }
  lean /= max(color.a, 1e-3);
  vec3 right = normalize(cross(vec3(0.0, 1.0, 0.0), toEye) + vec3(1e-5, 0.0, 0.0));
  Surface s = standardSurface(at, row);
  s.color = color.rgb / max(color.a, 1e-3);
  float mip = max(log2(length(dy) * float(textureSize(sampler2D(textures[nonuniformEXT(row.baseColorMap)], samplers[nonuniformEXT(baseColorSamplerOf(row))]), 0).y)), 0.0);
  s.alpha = color.a * within * (1.0 + own.thicker * min(mip, 4.0));
  s.normal = normalize(right * lean.x + cross(toEye, right) * lean.y + toEye * sqrt(max(1.0 - dot(lean, lean), 0.0)));
  s.roughness = 0.9;
  s.occlusion = 0.8;
  // bark lets none through: a trunk stands in the middle, where a place in the picture is a height
  float height = own.middle + (1.0 - 2.0 * inside.y) * own.halfHeight / max(sqrt(1.0 - toEye.y * toEye.y), 0.1);
  s.diffuseTransmission = own.through * smoothstep(own.crownFrom - 1.0, own.crownFrom, height);
  return s;
}

Surface surface(SurfacePoint at, MaterialRow row, PlantOwn own) {
  vec2 p = vec2(at.origin.xz) + at.place.xz;
  vec3 tint = plantTint(p);
  float sky = own.isShaded != 0 ? skyUnderCrowns(own.ground, p, float(at.origin.y) + at.place.y) : 1.0;
  if (at.uv.y < viewsTo) {
    Surface s = farPlant(at, row, own);
    s.color *= tint;
    s.occlusion *= sky;
    return s;
  }
  Surface s = standardSurface(at, row);
  // the sky is seen by what is outside of the crown
  s.occlusion = (0.15 + 0.85 * at.color.g) * sky;
  if (at.uv.y > leavesFrom) {
    s.color *= tint;
    // a twig that is seen by its edge would be a line; from a light it may be
    if (push.views.at[gl_ViewIndex].near > 0.0) {
      vec3 face = cross(dFdx(at.place), dFdy(at.place));
      s.alpha *= smoothstep(0.02, 0.16, abs(dot(face, at.toEye)) / max(length(face), 1e-20));
    }
  } else {
    s.diffuseTransmission = 0.0;
    s.occlusion *= 0.6;
    if (at.uv.x < 0.5) s.alpha = 1.0;
  }
  return s;
}
