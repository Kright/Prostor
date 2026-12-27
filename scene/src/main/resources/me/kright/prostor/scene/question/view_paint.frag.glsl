// gives: void main()
// takes: signal, table
#extension GL_EXT_multiview : require
#extension GL_EXT_samplerless_texture_functions : require
layout(push_constant) uniform Push { PaintPush push; };
layout(location = 0) out vec4 shown;

vec3 colorOf(float number) {
  GpuViewStop before = push.stops.at[0];
  for (int i = 1; i < push.count; i++) {
    GpuViewStop next = push.stops.at[i];
    if (number < next.at) return mix(vec3(before.red, before.green, before.blue), vec3(next.red, next.green, next.blue), clamp((number - before.at) / (next.at - before.at), 0.0, 1.0));
    before = next;
  }
  return vec3(before.red, before.green, before.blue);
}

void main() {
  ivec2 texel = ivec2(gl_FragCoord.xy * push.place.scale) + ivec2(push.place.x, push.place.y);
  vec4 number = texelFetch(arrays[push.numbers], ivec3(texel, gl_ViewIndex), 0);
  vec3 code;
  if (push.count == 0) code = push.isSum != 0 ? toSrgb(min(number.rgb, vec3(1.0))) : number.rgb;
  else if (push.isSum != 0) code = colorOf(number.x);
  else {
    // see view.frag: a share of the pixel each, and the rest has none
    float onScale = number.a - number.y - number.z;
    code = (onScale > 0.0 ? onScale * colorOf(number.x / onScale) : vec3(0.0)) + number.y * vec3(1.0, 0.0, 1.0) + number.z * vec3(0.4);
  }
  int signal = push.place.signal;
  shown = vec4(signal >= firstHdrSignal ? hdrSignal(signal, push.place.paper * fromSrgb(code)) : code, push.place.opacity);
}
