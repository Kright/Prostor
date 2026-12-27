// gives: void main()
// takes: cones, glare_seen, picture_light, screen, table
#extension GL_EXT_multiview : require
#extension GL_EXT_samplerless_texture_functions : require
layout(push_constant) uniform Push { EyeTonePush push; };
layout(location = 0) out vec4 shown;

// Rods see hardly any red. Cones alone get used to the colour of light, so a night stays without colours. `rods` is the light of day on smooth reflectances, seen by V'(lambda) and by the primaries of
// Rec. 709, least squares; a grey is as bright to both.
vec3 byRodsAndCones(vec3 color, float share) {
  const vec3 rods = vec3(0.01, 0.58, 0.41);
  const vec3 blueGrey = vec3(0.811, 1.014, 1.419);
  vec3 byCones = push.hasGains == 0 ? color : max(fromCones * (push.gains * (toCones * color)), 0.0);
  return mix(dot(color, rods) * blueGrey, byCones, share);
}

vec3 toOklab(vec3 color) {
  const mat3 cones = mat3(0.4122214708, 0.2119034982, 0.0883024619, 0.5363325363, 0.6806995451, 0.2817188376, 0.0514459929, 0.1073969566, 0.6299787005);
  const mat3 opponents = mat3(0.2104542553, 1.9779984951, 0.0259040371, 0.7936177850, -2.4285922050, 0.7827717662, -0.0040720468, 0.4505937099, -0.8086757660);
  return opponents * pow(cones * color, vec3(1.0 / 3.0));
}

vec3 fromOklab(vec3 lab) {
  const mat3 cones = mat3(1.0, 1.0, 1.0, 0.3963377774, -0.1055613458, -0.0894841775, 0.2158037573, -0.0638541728, -1.2914855480);
  const mat3 colors = mat3(4.0767416621, -1.2684380046, -0.0041960863, -3.3077115913, 2.6097574011, -0.7034186147, 0.2309699292, -0.3413193965, 1.7076147010);
  vec3 lms = cones * lab;
  return colors * (lms * lms * lms);
}

// 1 - (1 - knee)² / (light - 2 * knee + 1): the slope is 1 on both sides of the knee, the peak is reached at infinity
vec3 bent(vec3 light) {
  return mix(light, 1.0 - push.roomSquared / (light - push.pole), greaterThan(light, vec3(push.knee)));
}

// By each channel alone a light of nearly one primary goes to white by way of its neighbour, red by yellow, and a pure one never does. So both channels under the largest go as the least one and a
// share of the largest there. A sunset has more of its second channel and stays as it is.
vec3 nearPrimary(vec3 color, float largest) {
  float middle = max(min(color.r, color.g), min(max(color.r, color.g), color.b));
  float least = min(color.r, min(color.g, color.b));
  float isPrimary = 1.0 - smoothstep(0.02, 0.12, middle / largest);
  vec3 others = mix(color, vec3(least + 0.01 * largest), isPrimary);
  return mix(others, color, equal(color, vec3(largest)));
}

// 0 to 1, even over any few pixels side by side (Jimenez, 2014)
float fixedPattern(vec2 pixel) {
  return fract(52.9829189 * fract(dot(pixel, vec2(0.06711056, 0.00583715))));
}

void main() {
  vec2 pixel = gl_FragCoord.xy + vec2(push.x, push.y);
  vec3 stored = texelFetch(arrays[push.picture], ivec3(ivec2(pixel), gl_ViewIndex), 0).rgb;
  ScreenData onto = push.onto.at[0];
  if (isBroken(stored)) {
    shown = vec4(brokenOn(onto), 1.0);
    return;
  }

  // of the peak from here on: one curve for all screens
  vec4 halo;
  stored = max(stored, 0.0);
  vec3 left = withGlare(push.glare.at[0], stored, pixel, gl_ViewIndex, halo);
  // by the light that comes from there, not by what the glare has left of it
  float share = conesShare(dot((stored + halo.rgb) / white, luminance) * push.nitsOfWhite);
  vec3 color = byRodsAndCones(left / white, share);
  float ofHalo = dot(halo.rgb, luminance);
  if (ofHalo > 0.0) color += byRodsAndCones(halo.rgb / white, max(share, min(halo.a / ofHalo, 1.0)));
  color *= onto.perHeadroom;
  float largest = max(color.r, max(color.g, color.b));
  vec3 result = color;
  if (largest > push.knee) {
    float left = bent(vec3(largest)).r / largest;
    result = clamp(fromOklab(mix(toOklab(bent(nearPrimary(color, largest))), toOklab(color * left), sqrt(left))), 0.0, 1.0);
  }
  shown = vec4(onScreen(onto, result * onto.headroom) + push.pattern * (fixedPattern(gl_FragCoord.xy) - 0.5) / 255.0, 1.0);
}
