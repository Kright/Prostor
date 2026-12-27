// gives: Surface surface(SurfacePoint at, MaterialRow row, MirrorParameters own)
// takes: sampling, surface

// A polished metal whose reflection is a picture of the world where the frame has drawn one, and the sky as on any metal elsewhere: far away, in
// another mirror. One that is aimed elsewhere than its mesh looks says so to rays too. The colour is the share of light that comes back; what is not metallic is dust.
Surface surface(SurfacePoint at, MaterialRow row, MirrorParameters own) {
  Surface s = standardSurface(at, row);
  if (!at.front) return s;
  // what helps a quad reads garbage from buffers in llvmpipe, and would never come to the last glass
  for (int i = 0; i < mostGlasses && own.glasses.at[i].perNit != 0.0; i++) {
    SeenGlass glass = own.glasses.at[i];
    vec3 from = at.place - glass.center;
    float across = dot(from, glass.across);
    float up = dot(from, glass.up);
    if (abs(across) > 1.0 || abs(up) > 1.0 || abs(dot(from, glass.normal)) > glass.depth) continue;

    vec3 on = at.place;
    if (glass.begins > 0.0) {
      // where the way from the eye meets the glass that is turned
      on += at.toEye * ((dot(from, glass.normal) - dot(from, glass.facing)) / max(dot(at.toEye, glass.facing), 0.05));
      across = dot(on - glass.center, glass.along);
      up = dot(on - glass.center, glass.above);
    }
    vec3 normal = normalize(glass.facing + across * glass.bendAcross + up * glass.bendUp + s.normal - at.normal);
    vec3 way = reflect(-at.toEye, normal);
    if (glass.begins > 0.0) {
      s.normal = normal;
      s.reflectsFrom = on - at.place + way * (max(glass.begins - dot(on - glass.center, glass.facing), 0.0) / max(dot(way, glass.facing), 0.05));
    }
    if (glass.perNit < 0.0 || gl_HelperInvocation || distance(at.toEye, normalize(glass.eye - at.place)) > 1e-4) break;

    vec4 seen = vec4(on + mirrorReach * way, 1.0);
    vec2 texel = vec2(dot(glass.toX, seen), dot(glass.toY, seen)) / dot(glass.toDepth, seen);
    Surface shown = pictured(s, glass.perNit * mirrored(glass, clamp(texel, vec2(glass.leastX, glass.leastY), vec2(glass.mostX, glass.mostY))));
    if (glass.share == 1.0) return shown;
    // As much of the metal is left to the sky. It stays smooth: rougher the sun would lie broad on it.
    s.emission = mix(s.emission, shown.emission, glass.share);
    s.color = mix(s.color, shown.color, glass.share);
    s.metallic = mix(s.metallic, shown.metallic, glass.share);
    // At a grazing angle a smooth metal of any colour is white, and a picture is not: that goes with the share too.
    float colored = dot(s.color, vec3(1.0 / 3.0));
    float white = (1.0 - colored) * pow(1.0 - clamp(dot(s.normal, at.toEye), 0.0, 1.0), 5.0);
    s.occlusion *= 1.0 - glass.share * white / max(colored + white, 1e-6);
    return s;
  }
  s.polished = true;
  return s;
}
