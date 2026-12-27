// gives: void main()
// takes: chosen_version, cover_owned, light, lighting, map_handle, material_row, material_type, over, passed_in, rays_viewed, scene_push, scene_view, surface, surface_point, table, triangle_of, triangle_pixels, viewed_in

// Of a sample. a: 1 where there is anything, so the average knows how much of a pixel has a number. A colour in rgb, or a number in x, 1 in y for magenta and in z
// for grey in place of it.
layout(location = 0) out vec4 number;

const vec4 grey = vec4(0.0, 0.0, 1.0, 1.0);

// in the mesh, counted on from that of the node: the end of the chain tells of the version before it
float versionOf(SceneViewData asked) {
  ChosenVersion shown = shownWith(asked.chosen.at[viewedObject()], push.samples);
  int version = isViewedCoarser() ? nextOf(shown) : versionOf(shown);
  int end = version + 1;
  while (!isinf(asked.versions.at[end].error)) end++;
  LodVersion last = asked.versions.at[end];
  int ofNode = asked.hasLods != 0 ? asked.lods.at[viewedObject()].number : 0;
  return float(ofNode + max(last.vertexOffset - (end - 1 - version), last.firstIndex));
}

vec4 texelsPerMetre(SurfacePoint at, MaterialRow row) {
  vec2 size = hasBaseColorMap(row) ? vec2(textureSize(sampler2D(textures[nonuniformEXT(imageOf(row.baseColorMap))], samplers[nonuniformEXT(baseColorSamplerOf(row))]), 0)) : vec2(0.0);
  vec2 uv = size * vec2(dot(row.uvX, vec3(at.uv, 1.0)), dot(row.uvY, vec3(at.uv, 1.0)));
  float texels = abs(determinant(mat2(dFdx(uv), dFdy(uv))));
  float metres = length(cross(dFdx(at.place), dFdy(at.place)));
  return hasBaseColorMap(row) ? vec4(0.5 * log2(max(texels, 1e-12) / max(metres, 1e-12)), 0.0, 0.0, 1.0) : grey;
}

void main() {
  coverOwnedSamples();
  SceneViewData asked = sceneViewAt(push.reflections);
  if (asked.view == viewOverdraw || asked.view == viewLayers) {
    number = vec4(1.0);
    return;
  }

  SurfacePoint at = surfacePoint(push.views.at[gl_ViewIndex]);
  MaterialRow row = push.materials.at[passed.material];
  // neighbours are asked for every pixel, whatever its material
  vec3 side = triangleOf(at);
  if (isThin(row)) at = thinPoint(at, side);
  Surface s = surfaceOf(at, row);
  if (!isOver) s.transmission = 0.0;
  float opacity = viewedOpacity(s, row);
  if (asked.view == viewRays || asked.view == viewRayLight) {
    // a list without rays has no address; the back of what is blended sends none
    bool isAsked = asked.isTraced != 0 && (at.front || !isBlended(row));
    vec4 rays = isAsked ? raysViewed(asked.reflections, s, at) : vec4(0.0);
    number = vec4(asked.view == viewRays ? vec3(rays.a, 0.0, 0.0) : toFrame(opacity * rays.rgb, push.views.at[gl_ViewIndex].scale / pictureWhite), 1.0);
    return;
  }
  // the differences of neighbours, before some of them are gone
  vec2 triangle = trianglePixels();
  vec4 texels = texelsPerMetre(at, row);
  // over half of what lies behind
  if (opacity * (1.0 - s.transmission) < 0.5) discard;

  switch (asked.view) {
    case viewTriangles: number = triangle.y > 0.0 ? vec4(0.0, 1.0, 0.0, 1.0) : vec4(clamp(log2(triangle.x), -16.0, 16.0), 0.0, 0.0, 1.0); break;
    case viewVersions: number = vec4(versionOf(asked), 0.0, 0.0, 1.0); break;
    case viewNormals: number = vec4(0.5 * s.normal + 0.5, 1.0); break;
    case viewSunMaps: number = vec4(sunMapsAt(push.light, at.place), 1.0); break;
    case viewLamps: number = vec4(float(lampsAt(push.light, at.place)), 0.0, 0.0, 1.0); break;
    case viewTexels: number = texels; break;
    default: number = grey;
  }
}
