// gives: void main()
// takes: picture_light, screen, table
#extension GL_EXT_multiview : require
#extension GL_EXT_samplerless_texture_functions : require
layout(push_constant) uniform Push { TonePush push; };
layout(location = 0) out vec4 shown;

// the slope is 1 on both sides of the knee
float bent(float light) {
  const float knee = 0.8;
  const float room = 1.0 - knee;
  return light <= knee ? light : knee + room * (1.0 - exp((knee - light) / room));
}

void main() {
  vec3 stored = texelFetch(arrays[push.picture], ivec3(ivec2(gl_FragCoord.xy) + ivec2(push.x, push.y), gl_ViewIndex), 0).rgb;
  ScreenData onto = push.onto.at[0];
  // of the peak: one curve for all screens
  vec3 color = stored / white * onto.perHeadroom;
  float largest = max(color.r, max(color.g, color.b));
  if (largest > 0.0) color *= bent(largest) / largest;
  shown = vec4(isBroken(stored) ? brokenOn(onto) : onScreen(onto, color * onto.headroom), 1.0);
}
