// gives: struct Surface; struct SurfacePoint; Surface standardSurface(SurfacePoint at, MaterialRow row); Surface pictured(Surface s, vec3 seen); SurfacePoint thinPoint(SurfacePoint at, vec3 triangle)
// gives: vec3 mappedNormal(SurfacePoint at, MaterialRow row, vec2 xy); vec2 worldUv(SurfacePoint at, float metres)
// takes: material_row, sampling

// what a pixel sees of a mesh; the normal, the tangent and its sign are those of the side that is seen
struct SurfacePoint {
  vec3 place;      // metres from `origin`, as all places of a frame
  vec3 normal;     // of the mesh, unit
  vec4 tangent;    // w * cross(normal, tangent.xyz) is up in the picture of a normal map
  vec2 uv;         // of the mesh
  vec4 color;      // of the vertices, white where there is none
  vec3 toEye;      // unit
  ivec3 origin;    // of the frame, whole metres
  bool front;
};

struct Surface {
  vec3 color;
  float alpha;
  vec3 normal;     // unit
  float metallic;
  vec3 emission;   // cd/m2
  float roughness;
  float occlusion; // of the sky alone
  float transmission;
  float diffuseRoughness;
  float specular;  // the weight of the reflection of what is no metal
  float diffuseTransmission;     // of the light under the reflection, what leaves on the other side
  vec3 diffuseTransmissionColor; // times `color`
  bool polished;   // a mirror: where rays go, it shows the lamps and the sun themselves
  vec3 reflectsFrom; // metres from its place to where what it mirrors begins, for a glass that is thought to stand otherwise than its mesh; 0 for all else
  vec3 evenNormal; // unit, `normal` without fine relief: a lamp that shines along the surface sees this one, or half of the relief would be black; 0: lamps see `normal` alone
};

// The coordinates of a texture that lies on the world, seen from above; metres: of one tile, whole or 1 / whole, so it goes on without a
// seam wherever the origin moves.
vec2 worldUv(SurfacePoint at, float metres) {
  ivec2 tile = ivec2(max(int(round(metres)), 1));
  ivec2 start = at.origin.xz - at.origin.xz / tile * tile;
  return (vec2(start) + at.place.xz) / metres;
}

// xy: of a normal map, -1 to 1. It leans along the picture; where the uv of the material turn or mirror that, along the uv of the mesh.
vec3 mappedNormal(SurfacePoint at, MaterialRow row, vec2 xy) {
  vec2 alongU = vec2(row.uvX.x, row.uvY.x);
  vec2 alongV = vec2(row.uvX.y, row.uvY.y);
  vec2 inPicture = vec2(xy.x, -xy.y);    // v grows downwards
  float x = dot(alongU, inPicture) / max(length(alongU), 1e-20);
  float y = -dot(alongV, inPicture) / max(length(alongV), 1e-20);
  float z = sqrt(max(1.0 - dot(xy, xy), 0.0));
  vec3 bitangent = at.tangent.w * cross(at.normal, at.tangent.xyz);
  return normalize(x * at.tangent.xyz + y * bitangent + z * at.normal);
}

// `at` is of a thin thing, whose normal is believed: one that looks away from the eye is mirrored in the triangle, not turned round. So grass whose normals look up is lit from above on both
// sides, a leaf with its own normals has two sides, and which side of the triangle is the front changes nothing. triangle: its normal, towards the eye
SurfacePoint thinPoint(SurfacePoint at, vec3 triangle) {
  float side = at.front ? 1.0 : -1.0;
  at.normal *= side;
  at.tangent *= side;
  float across = dot(at.normal, triangle);
  if (across < 0.0) {
    at.normal -= 2.0 * across * triangle;
    at.tangent = vec4(at.tangent.xyz - 2.0 * dot(at.tangent.xyz, triangle) * triangle, -at.tangent.w);
  }
  return at;
}

// that of the Material
Surface standardSurface(SurfacePoint at, MaterialRow row) {
  vec2 uv = vec2(dot(row.uvX, vec3(at.uv, 1.0)), dot(row.uvY, vec3(at.uv, 1.0)));
  vec4 base = hasBaseColorMap(row) ? sampled(row.baseColorMap, baseColorSamplerOf(row), uv) : vec4(1.0);
  vec3 maps = hasSurfaceMap(row) ? sampled(row.surfaceMap, surfaceSamplerOf(row), uv).rgb : vec3(1.0);

  Surface s;
  s.color = row.baseColor * base.rgb * at.color.rgb;
  s.alpha = row.opacity * base.a * at.color.a;
  s.normal = hasNormalMap(row) ? mappedNormal(at, row, sampled(row.normalMap, normalSamplerOf(row), uv).xy * 2.0 - 1.0) : at.normal;
  s.metallic = row.metallic * maps.b;
  s.emission = hasEmissionMap(row) ? row.emission * sampled(row.emissionMap, emissionSamplerOf(row), uv).rgb : row.emission;
  s.roughness = row.roughness * maps.g;
  s.occlusion = maps.r;
  s.transmission = transmissionOf(row);
  s.diffuseRoughness = diffuseRoughnessOf(row);
  s.specular = specularOf(row);
  vec4 through = throughOf(row);
  s.diffuseTransmission = through.a;
  s.diffuseTransmissionColor = through.rgb;
  s.polished = false;
  s.reflectsFrom = vec3(0.0);
  s.evenNormal = vec3(0.0);
  return s;
}

// What it reflects shows `seen`, cd/m2, and no more of the sky: dust alone is lit, as dull as can be.
Surface pictured(Surface s, vec3 seen) {
  s.emission = s.metallic * s.color * seen;
  s.color *= 1.0 - s.metallic;
  s.metallic = 1.0;
  s.roughness = 1.0;
  return s;
}
