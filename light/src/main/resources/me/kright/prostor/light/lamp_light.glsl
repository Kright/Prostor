// gives: vec3 lampLight(uvec2 light, Reflector r, vec3 place, vec3 triangle, vec3 pixelX, vec3 pixelY)
// takes: brdf, candela, lamp_grid, lamp_list, lamp_ray, lamp_shadow
// cd/m2 towards the eye from the light of all lamps; triangle: its unit normal, not the interpolated one;
// pixelX, pixelY: what the pixel covers there, dFdx and dFdy of the place for one that sees it itself
vec3 lampLight(uvec2 light, Reflector r, vec3 place, vec3 triangle, vec3 pixelX, vec3 pixelY) {
  // nobody sees its light, and in llvmpipe what it reads seems to be garbage: the walk by the cells crashed
  if (gl_HelperInvocation) return vec3(0.0);

  LampList list = lampListAt(light);
  vec3 nits = vec3(0.0);
  if (list.grids == 0) return nits;

  for (int grid = 0; grid < 2; grid++) {
    LampsHere here = lampsHere(list, grid, place);
    for (int i = 0; i < here.count; i++) {
      int number = lampOf(here, i);
      LampRow lamp = list.lamps.at[number];
      LampRay ray = lampRay(lamp, list.origin, place);
      vec3 normal = normalInLight(r, ray.towards);
      if (!(ray.share > 0.0 && (dot(normal, ray.towards) > 0.0 || letsThrough(r)))) continue;

      float width = max(length(cross(pixelX, ray.towards)), length(cross(pixelY, ray.towards))) / ray.metres;
      vec3 lux = ray.share * candela(lamp, -ray.towards, width);
      if (lux == vec3(0.0)) continue;

      // a lobe as wide as the lens is seen from here: its glint is no brighter than the lens
      Reflector seen = r;
      seen.normal = normal;
      seen.alpha = min(sqrt(r.alpha * r.alpha + 0.25 * ray.lens / (ray.metres * ray.metres + ray.lens)), 1.0);
      vec3 sent = reflectedLight(seen, ray.towards);
      // glass away from the glint: a white wall sends 0.3
      if (max(sent.r, max(sent.g, sent.b)) < 1e-5) continue;

      // before the shadow: three numbers less live through its filter, 8 % of a cabin by night
      sent *= lux;
      nits += lampShare(light, number, place, litSide(r, triangle, ray.towards)) * sent;
    }
  }
  return nits;
}
