// gives: void main()
// takes: eye_field, picture_light, table
#extension GL_EXT_multiview : require
#extension GL_EXT_samplerless_texture_functions : require
layout(push_constant) uniform Push { GlareGatheredPush push; };
layout(location = 0) out vec4 gathered;

// Every pixel gives its light to the four texels around its place on the map, by the tent of its distance to them. So no light is lost or
// made, wherever the pixel is and however small what it shows. Here a texel takes what is given to it.
// In the fourth channel is the luminance that cones have of it by the light of its pixel: a bright point has its colour in a black night too.
vec4 givenBy(EyeScreen screen, vec2 at) {
  vec3 ray = rayOnMap(at);
  vec3 seen = vec3(dot(ray, screen.toX), dot(ray, screen.toY), dot(ray, screen.toAxis));
  if (seen.z <= 0.0) return vec4(0.0);

  // aside of a display the steps below grow without end, and the loop with them
  vec2 pixel = seen.xy / seen.z;
  vec2 corner = vec2(screen.x, screen.y);
  vec2 size = vec2(screen.width, screen.height);
  vec3 nearest = rayOf(screen, clamp(pixel, corner, corner + size));
  if (distance(normalize(nearest), normalize(ray)) > 2.0 * push.texel / length(ray)) return vec4(0.0);

  // how far on the picture a texel leads; a tent is not narrower than a pixel
  vec3 right = vec3(cos(at.x), 0.0, -sin(at.x)) * push.texel;
  vec3 down = vec3(0.0, -cosh(at.y), 0.0) * push.texel;
  vec2 stepX = (vec2(dot(right, screen.toX), dot(right, screen.toY)) - pixel * dot(right, screen.toAxis)) / seen.z;
  vec2 stepY = (vec2(dot(down, screen.toX), dot(down, screen.toY)) - pixel * dot(down, screen.toAxis)) / seen.z;
  stepX *= max(1.0, 1.0 / length(stepX));
  stepY *= max(1.0, 1.0 / length(stepY));
  float pixels = stepX.x * stepY.y - stepX.y * stepY.x;
  vec2 toMapX = vec2(stepY.y, -stepY.x) / pixels;
  vec2 toMapY = vec2(-stepX.y, stepX.x) / pixels;

  vec2 reach = abs(stepX) + abs(stepY);
  ivec2 first = ivec2(max(ceil(pixel - reach - 0.5), corner));
  ivec2 last = ivec2(min(floor(pixel + reach - 0.5), corner + size - 1.0));
  vec4 sum = vec4(0.0);
  for (int y = first.y; y <= last.y; y++) {
    for (int x = first.x; x <= last.x; x++) {
      vec2 aside = vec2(x, y) + 0.5 - pixel;
      float tent = max(1.0 - abs(dot(aside, toMapX)), 0.0) * max(1.0 - abs(dot(aside, toMapY)), 0.0);
      vec3 stored = texelFetch(arrays[push.picture], ivec3(x, y, gl_ViewIndex), 0).rgb;
      vec3 over = overLimit(stored, screen.limit);
      if (over != vec3(0.0)) sum += tent * vec4(over, dot(over, luminance) * conesShare(dot(max(stored, 0.0), luminance) / white * push.nitsOfWhite));
    }
  }
  return sum / abs(pixels);
}

void main() {
  vec2 aside = (gl_FragCoord.xy - 0.5 * vec2(push.width, push.height)) * push.texel;
  vec2 at = vec2(push.middleX + aside.x, push.middleY - aside.y);
  vec4 sum = vec4(0.0);
  for (int i = 0; i < push.count; i++) {
    if (push.screens.at[i].layer == gl_ViewIndex) sum += givenBy(push.screens.at[i], at);
  }
  gathered = sum;
}
