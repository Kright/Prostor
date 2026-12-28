// gives: vec4 levelMirrored(LevelViewAt views, vec3 place, vec3 toEye, vec3 normal, float spread)
// takes: table
// What stands over a level mirror and is seen in it: cd/m2 times the share of the pixel that shows such a thing, and that share. The rest is sky, and all of it is where the frame has no picture for this eye.
// normal: of the surface here, which need not be level; spread: how far the slopes go to and fro that the pixel does not see one by one

vec4 levelMirrored(LevelViewAt views, vec3 place, vec3 toEye, vec3 normal, float spread) {
  vec4 at = vec4(place, 1.0);
  int found = -1;
  for (int i = 0; i < mostLevelViews; i++) {
    LevelView view = views.at[i];
    if (view.perNit == 0.0) break;
    vec3 onDisplay = vec3(dot(view.toX, at), dot(view.toY, at), dot(view.toDepth, at));
    bool isSeen = onDisplay.z > 0.0 && all(greaterThanEqual(onDisplay.xy, onDisplay.z * vec2(view.leastX, view.leastY))) && all(lessThanEqual(onDisplay.xy, onDisplay.z * vec2(view.mostX, view.mostY)));
    if (isSeen && distance(toEye, normalize(view.eye - place)) < 1e-4) found = i;
  }
  // not read in the loop above: llvmpipe hung where it did so after a `continue`
  if (found < 0) return vec4(0.0);

  LevelView view = views.at[found];
  float ahead = dot(view.toDepth, at);
  vec2 still = vec2(dot(view.toX, at), dot(view.toY, at)) / ahead;
  // as far as it is to what a still mirror would show; more to a wave does not matter
  float depth = textureLod(sampler2D(textures[nonuniformEXT(view.depth)], samplers[nonuniformEXT(view.filtering)]), still, 0.0).r;
  float met = view.near / max(depth, 1e-7);
  float reach = clamp((met - ahead) / max(dot(view.toDepth.xyz, vec3(-toEye.x, toEye.y, -toEye.z)), 1e-3), 0.0, 1000.0);
  vec3 way = reflect(-toEye, normal);
  way.y = abs(way.y);
  vec4 lower = vec4(place + reach * way, 1.0);
  vec4 higher = vec4(place + reach * normalize(way + vec3(0.0, 2.0 * spread, 0.0)), 1.0);
  vec2 uv = vec2(dot(view.toX, lower), dot(view.toY, lower)) / dot(view.toDepth, lower);
  vec2 along = vec2(dot(view.toX, higher), dot(view.toY, higher)) / dot(view.toDepth, higher) - uv;
  vec2 rim = min(uv - vec2(view.leastX, view.leastY), vec2(view.mostX, view.mostY) - uv);
  vec2 texel = 1.0 / vec2(textureSize(sampler2D(textures[nonuniformEXT(view.seen)], samplers[nonuniformEXT(view.filtering)]), 0));
  vec4 seen = textureGrad(sampler2D(textures[nonuniformEXT(view.seen)], samplers[nonuniformEXT(view.filtering)]), clamp(uv, vec2(view.leastX, view.leastY), vec2(view.mostX, view.mostY)),
    vec2(max(texel.x, 0.15 * abs(along.y)), 0.0), vec2(along.x, max(abs(along.y), texel.y)));
  return vec4(seen.rgb * view.perNit, seen.a) * smoothstep(-0.25, -0.05, min(rim.x, rim.y));
}
