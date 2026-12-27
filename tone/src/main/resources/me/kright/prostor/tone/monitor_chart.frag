// gives: void main()
// takes: eye_field, screen
#extension GL_EXT_multiview : require
layout(push_constant) uniform Push { MonitorChartPush push; };
layout(location = 0) out vec4 shown;

// two pixels wide wherever it is; `far` is in radians, a pixel of it `pixel`
float line(float far, float pixel) {
  return clamp(1.5 - abs(far) / pixel, 0.0, 1.0);
}

vec3 chart(vec3 ray, float pixel) {
  vec3 light = vec3(0.02);
  // planes through the eye: the one along the row of rings brighter, two more on each side, and those that lean by 45 degrees through every second ring
  for (int i = -2; i <= 2; i++) {
    float height = radians(6.0) * float(i);
    light = max(light, line(asin(clamp(dot(ray, vec3(0.0, cos(height), -sin(height))), -1.0, 1.0)), pixel) * vec3(i == 0 ? 1.0 : 0.4));
  }
  const float step = radians(10.0);
  float nearest = round(atan(ray.x, ray.z) / step);
  // a leaning line goes as far aside as up
  for (float i = nearest - 9.0; i <= nearest + 9.0; i++) {
    float turn = i * step;
    vec3 middle = vec3(sin(turn), 0.0, cos(turn));
    vec3 right = vec3(cos(turn), 0.0, -sin(turn));
    bool isEven = mod(i, 2.0) == 0.0;
    vec3 color = isEven ? vec3(1.0, 0.6, 0.1) : vec3(0.1, 0.7, 1.0);
    light = max(light, line(atan(length(cross(ray, middle)), dot(ray, middle)) - radians(8.0), pixel) * color);
    if (isEven) {
      vec3 up = vec3(0.0, 1.0, 0.0);
      light = max(light, line(asin(clamp(dot(ray, (right + up) * sqrt(0.5)), -1.0, 1.0)), pixel) * vec3(0.3));
      light = max(light, line(asin(clamp(dot(ray, (right - up) * sqrt(0.5)), -1.0, 1.0)), pixel) * vec3(0.3));
    }
  }
  return light;
}

void main() {
  vec2 pixel = gl_FragCoord.xy + vec2(push.x, push.y);
  vec3 light = vec3(0.0);
  for (int i = 0; i < push.count; i++) {
    EyeScreen display = push.displays.at[i];
    if (isOn(display, pixel, gl_ViewIndex)) {
      vec3 ray = rayOf(display, pixel);
      light = chart(normalize(ray), length(display.rayY) / length(ray));
      break;
    }
  }
  shown = vec4(onScreen(push.onto.at[0], light), 1.0);
}
