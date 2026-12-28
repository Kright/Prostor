// gives: void main()
// takes: table, views
#extension GL_EXT_samplerless_texture_functions : require
layout(local_size_x = 8, local_size_y = 8) in;
layout(push_constant) uniform Push { LevelPush push; };

const int mostSteps = 24;

// Leaves out the sky, of which a surface that mirrors has a better one, blurred as it is rough. What the camera sees under the level, the bottom at a shore or a sunken rock, is not in the mirror:
// there it takes the nearest that is over it, up from there.
void main() {
  ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
  if (any(greaterThanEqual(texel, push.size))) return;
  texel += push.corner;
  GpuView view = push.view.at[0];
  vec2 pixel = vec2(texel) + 0.5;
  vec3 ray = rayAt(view, pixel);
  vec4 seen = vec4(0.0);
  float depth = 0.0;
  for (int i = 0; i < mostSteps; i++) {
    ivec2 from = ivec2(pixel);
    if (any(lessThan(from, push.corner)) || any(greaterThanEqual(from, push.corner + push.size))) break;
    depth = texelFetch(textures[push.depth], from, 0).r;
    if (depth == 0.0) break;
    if (placeAt(view, vec2(from) + 0.5, depth).y >= push.level) {
      seen = vec4(texelFetch(textures[push.color], from, 0).rgb, 1.0);
      break;
    }
    depth = 0.0;
    // by one texel, by two and so on
    vec4 higher = view.clip * vec4(view.eye + ray + vec3(0.0, 1e-3 * length(ray), 0.0), 1.0);
    vec4 here = view.clip * vec4(view.eye + ray, 1.0);
    pixel += normalize((higher.xy / higher.w - here.xy / here.w) * vec2(push.size) * vec2(1.0, -1.0)) * float(i + 1);
  }
  imageStore(storages[push.toSeen], texel, seen);
  imageStore(storages[push.toDepth], texel, vec4(depth));
}
