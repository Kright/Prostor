// gives: const bool seesLights; vec3 mirroredLight(Surface s, SurfacePoint at, Reflector r, vec3 triangle, float roughness)
// gives: vec3 raysMet(uvec2 reflections, Surface s, SurfacePoint at, Reflector r, vec3 triangle, float roughness, out float share); int raysSent
// takes: brdf, environment, lighting, material_row, object_extra, places, position, ray_frame, ray_stand_in, ray_thing, sampling, scene_push, shown_side, surface, surface_light
// takes: vertex_color, vertex_position, vertex_surface

const bool seesLights = true;
// by this pixel so far, for who counts them
int raysSent = 0;

struct RayHit {
  float metres;     // negative: nothing
  int object;
  int thing;        // of `RayThing`
  int triangle;
  vec2 inside;      // the shares of its second and third corner
};

struct RaySurface {
  SurfacePoint at;
  vec3 triangle;    // its unit normal, towards where the ray came from
  float uvPerMetre;
  float lift;       // metres that a ray starts away from it
};

int rayIndexOf(RayFrame rays, int thing, int number) {
  if (hasWideIndices(thing)) return rays.indices.at[number];
  return rays.indices.at[number >> 1] >> (16 * (number & 1)) & 0xffff;
}

ivec3 rayCornersOf(RayFrame rays, int thing, int triangle) {
  LodVersion version = rays.versions.at[rayVersionOf(thing)];
  int first = version.firstIndex + 3 * triangle;
  return version.vertexOffset + ivec3(rayIndexOf(rays, thing, first), rayIndexOf(rays, thing, first + 1), rayIndexOf(rays, thing, first + 2));
}

vec4 rayColorOf(int object, ivec3 corners, vec3 shares) {
  ObjectExtra extra = push.extras.at[object];
  if (!hasColors(extra)) return vec4(1.0);
  ivec3 at = corners + extra.colors;
  return colorOf(push.colors.at[at.x]) * shares.x + colorOf(push.colors.at[at.y]) * shares.y + colorOf(push.colors.at[at.z]) * shares.z;
}

// metres that a ray starts away from the surface it leaves: what floats are off by, for places near the origin and far from it; a triangle of kilometres needs more, `lift`
float rayLift(vec3 place) {
  return 1e-4 + 1e-5 * length(place);
}

RaySurface raySurfaceOf(RayFrame rays, RayHit hit, vec3 direction, ivec3 origin) {
  ObjectPlace stand = push.places.at[hit.object];
  ivec3 c = rayCornersOf(rays, hit.thing, hit.triangle);
  vec3 shares = vec3(1.0 - hit.inside.x - hit.inside.y, hit.inside);
  vec3 a = positionOf(push.positions.at[c.x]), b = positionOf(push.positions.at[c.y]), d = positionOf(push.positions.at[c.z]);
  VertexSurface ofA = push.surfaces.at[c.x], ofB = push.surfaces.at[c.y], ofD = push.surfaces.at[c.z];
  vec3 across = stand.scale * stand.scale * turned(stand.rotor, cross(b - a, d - a));
  float area = max(length(across), 1e-12);
  // counter-clockwise from the front, as in the rasterizer
  bool front = dot(across, direction) < 0.0;
  float side = front ? 1.0 : -1.0;

  RaySurface met;
  met.at.place = scenePosition(stand, a * shares.x + b * shares.y + d * shares.z, origin);
  met.at.normal = side * turned(stand.rotor, normalize(normalOf(ofA) * shares.x + normalOf(ofB) * shares.y + normalOf(ofD) * shares.z));
  vec4 tangent = tangentOf(ofA);
  vec3 along = normalize(tangent.xyz * shares.x + tangentOf(ofB).xyz * shares.y + tangentOf(ofD).xyz * shares.z);
  met.at.tangent = side * vec4(turned(stand.rotor, along), tangent.w);
  met.at.uv = uvOf(ofA) * shares.x + uvOf(ofB) * shares.y + uvOf(ofD) * shares.z;
  met.at.color = rayColorOf(hit.object, c, shares);
  met.at.toEye = -direction;
  met.at.origin = origin;
  met.at.front = front;
  met.triangle = across * (side / area);
  vec3 sides = max(abs(b - a), abs(d - a));
  met.lift = max(rayLift(met.at.place), 5e-7 * stand.scale * max(sides.x, max(sides.y, sides.z)));
  vec2 ab = uvOf(ofB) - uvOf(ofA), ad = uvOf(ofD) - uvOf(ofA);
  met.uvPerMetre = sqrt(abs(ab.x * ad.y - ab.y * ad.x) / area);
  return met;
}

bool isHole(RayFrame rays, int object, int thing, int triangle, vec2 inside) {
  MaterialRow row = push.materials.at[push.places.at[object].material];
  ivec3 c = rayCornersOf(rays, thing, triangle);
  vec3 shares = vec3(1.0 - inside.x - inside.y, inside);
  float alpha = row.opacity * rayColorOf(object, c, shares).a;
  if (hasBaseColorMap(row)) {
    vec2 uv = uvOf(push.surfaces.at[c.x]) * shares.x + uvOf(push.surfaces.at[c.y]) * shares.y + uvOf(push.surfaces.at[c.z]) * shares.z;
    // the finest: the others are made to have as many holes
    coveredUv = 0.0;
    alpha *= sampled(row.baseColorMap, baseColorSamplerOf(row), vec2(dot(row.uvX, vec3(uv, 1.0)), dot(row.uvY, vec3(uv, 1.0)))).a;
    coveredUv = -1.0;
  }
  return alpha < row.threshold;
}

RayHit rayHit(RayFrame rays, vec3 from, vec3 direction) {
  raysSent++;
  rayQueryEXT query;
  rayQueryInitializeEXT(query, accelerationStructureEXT(rays.through), gl_RayFlagsNoneEXT, rayMaskOf(shownSide), from, 0.0, direction, rays.metres);
  while (rayQueryProceedEXT(query)) {
    if (rayQueryGetIntersectionTypeEXT(query, false) == gl_RayQueryCandidateIntersectionTriangleEXT &&
        !isHole(rays, rayQueryGetIntersectionInstanceCustomIndexEXT(query, false),
          int(rayQueryGetIntersectionInstanceShaderBindingTableRecordOffsetEXT(query, false)),
          rayQueryGetIntersectionPrimitiveIndexEXT(query, false), rayQueryGetIntersectionBarycentricsEXT(query, false))) {
      rayQueryConfirmIntersectionEXT(query);
    }
  }
  if (rayQueryGetIntersectionTypeEXT(query, true) == gl_RayQueryCommittedIntersectionNoneEXT) return RayHit(-1.0, 0, 0, 0, vec2(0.0));
  return RayHit(rayQueryGetIntersectionTEXT(query, true),
    rayQueryGetIntersectionInstanceCustomIndexEXT(query, true),
    int(rayQueryGetIntersectionInstanceShaderBindingTableRecordOffsetEXT(query, true)),
    rayQueryGetIntersectionPrimitiveIndexEXT(query, true),
    rayQueryGetIntersectionBarycentricsEXT(query, true));
}

// normals between vertices bend a reflection below the triangle at its edges
vec3 rayAbove(vec3 direction, vec3 triangle) {
  return normalize(direction + triangle * max(0.01 - dot(direction, triangle), 0.0));
}

// a lens as large as the cone at least, or a far one would be missed by most rays
vec3 rayLensGlow(int lens, vec3 from, vec3 direction, float angle) {
  GpuView view = push.views.at[gl_ViewIndex];
  view.eye = from;
  vec3 aside = normalize(cross(direction, abs(direction.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0)));
  view.rayX = angle * aside;
  view.rayY = angle * cross(direction, aside);
  return lensGlow(push.light, lens, view);
}

// cd/m2 that come along a ray, by the mirrors it meets too; width: metres of its cone at the beginning, spread: radians it opens by
vec3 rayLight(RayFrame rays, vec3 from, vec3 direction, float width, float spread, float roughness, ivec3 origin) {
  vec3 light = vec3(0.0);
  vec3 weight = vec3(1.0);
  // what gives highlights has the lamps in them already
  bool seesLenses = roughness == 0.0;
  for (int turn = 0; turn < rays.turns; turn++) {
    RayHit hit = rayHit(rays, from, direction);
    if (hit.metres < 0.0) break;

    MaterialRow row = push.materials.at[push.places.at[hit.object].material];
    RaySurface met = raySurfaceOf(rays, hit, direction, origin);
    width += spread * hit.metres;
    float uvOfMaterial = sqrt(abs(row.uvX.x * row.uvY.y - row.uvX.y * row.uvY.x));
    coveredUv = width * met.uvPerMetre * uvOfMaterial / max(-dot(met.triangle, direction), 0.1);
    if (isThin(row)) met.at = thinPoint(met.at, met.triangle);
    Surface s;
    if (isRayStandIn(hit.thing)) {
      met.at = stoodFor(met.at);
      // its triangles lean otherwise than that
      met.triangle = met.at.normal;
      s = standInSurface(met.at, row);
    } else s = standardSurface(met.at, row);
    coveredUv = -1.0;
    bool isGlass = isRayGlass(hit.thing);
    if (!isGlass) s.transmission = 0.0;
    s.normal = normalize(s.normal + met.at.toEye * max(0.001 - dot(s.normal, met.at.toEye), 0.0));

    float behind;
    float dull = max(s.roughness, leastRoughness);
    Reflector r = surfaceReflector(s, met.at, dull, behind);
    vec3 next = rayAbove(reflect(direction, s.normal), met.triangle);
    // a ray goes on one way: through glass, whose mirror is the sky
    vec3 mirrored = isGlass ? skyRadiance(push.sky, met.at.place, next, dull) : vec3(0.0);
    vec3 nits = surfaceLight(s, r, mirrored, met.at.place, met.triangle, vec3(width, 0.0, 0.0), vec3(0.0, width, 0.0));
    ObjectExtra extra = push.extras.at[hit.object];
    if (extra.lens < 0) nits += extra.emission * s.emission;
    else if (seesLenses) nits += extra.emission * s.emission * rayLensGlow(extra.lens, from, direction, width / max(hit.metres, 0.01)) / max(row.emission, 1e-6);

    vec3 air;
    vec3 clear = airShare(push.sky, from, met.at.place, air);
    if (isGlass) {
      float opacity = isBlended(row) ? s.alpha : 1.0;
      light += weight * (opacity * nits * clear + air);
      weight *= (1.0 - opacity * (1.0 - behind * tintOf(s))) * clear;
      from = met.at.place + direction * met.lift;
      continue;
    }
    light += weight * (nits * clear + air);
    weight *= s.occlusion * r.lobe * clear;
    from = met.at.place + met.triangle * met.lift;
    direction = next;
    roughness = max(roughness, dull);
    seesLenses = false;
    if (s.roughness > rays.mostRoughness || max(weight.x, max(weight.y, weight.z)) < rays.leastShare) break;
  }
  return light + weight * skyRadiance(push.sky, from, direction, roughness);
}

// cd/m2 that come along the mirrored way by rays; share: of them in all that comes, the rest is the sky; 0: no ray is sent
vec3 raysMet(uvec2 reflections, Surface s, SurfacePoint at, Reflector r, vec3 triangle, float roughness, out float share) {
  if (s.polished) roughness = 0.0;
  vec3 straight = reflect(-at.toEye, s.normal);
  vec3 turnX = dFdx(straight), turnY = dFdy(straight);
  vec3 stepX = dFdx(at.place), stepY = dFdy(at.place);
  share = 0.0;
  // behind a pane is a cabin or a room
  if (gl_HelperInvocation || (!at.front && s.transmission > 0.0)) return vec3(0.0);

  RayFrame rays = rayFrameAt(reflections);
  float narrow = 1.0 / sqrt(float(rays.rays));
  float turn = max(length(turnX), length(turnY)) * narrow;
  // where a pixel mirrors all that is around, no few rays are its mean
  float wanted = (1.0 - smoothstep(rays.mostRoughness, 1.5 * rays.mostRoughness, s.roughness)) * (1.0 - smoothstep(0.4, 0.8, turn));
  if (wanted * s.occlusion * max(r.lobe.x, max(r.lobe.y, r.lobe.z)) < rays.leastShare) return vec3(0.0);

  share = wanted;
  // the mesh of a glass that is thought to be turned says nothing of where rays go
  bool isTurned = s.reflectsFrom != vec3(0.0);
  vec3 facing = isTurned ? s.normal : triangle;
  vec3 from = isTurned ? at.place + s.reflectsFrom : at.place + triangle * rayLift(at.place);
  float width = max(length(cross(stepX, straight)), length(cross(stepY, straight))) * narrow;
  vec3 sum = vec3(0.0);
  for (int i = 0; i < rays.rays; i++) {
    // Hammersley, turned: of 4 a rotated grid, of 1 the middle
    vec2 offset = vec2((float(i) + 0.5) / float(rays.rays), fract(float(bitfieldReverse(uint(i))) * 2.3283064365386963e-10 + 0.5 / float(rays.rays))) - 0.5;
    vec3 direction = normalize(straight + offset.x * turnX + offset.y * turnY);
    sum += rayLight(rays, from + offset.x * stepX + offset.y * stepY, rayAbove(direction, facing), width, turn + s.roughness * s.roughness, roughness, at.origin);
  }
  return sum / float(rays.rays);
}

vec3 mirroredLight(Surface s, SurfacePoint at, Reflector r, vec3 triangle, float roughness) {
  vec3 sky = skyRadiance(push.sky, at.place, reflect(-at.toEye, s.normal), s.polished ? 0.0 : roughness);
  float share;
  vec3 met = raysMet(push.reflections, s, at, r, triangle, roughness, share);
  return share > 0.0 ? mix(sky, met, share) : sky;
}
