// gives: void main()
// takes: screen, signal
layout(push_constant) uniform Push { ScreenChartPush push; };
layout(location = 0) out vec4 shown;

const vec3 bars[7] = vec3[](vec3(1.0), vec3(0.5), vec3(0.18), vec3(0.03), vec3(0.5, 0.0, 0.0), vec3(0.0, 0.5, 0.0), vec3(0.0, 0.0, 0.5));

bool isIn(vec2 at, float middle, float halfWidth, float halfHeight) {
  return abs(at.x - middle) < halfWidth && abs(at.y - 0.5) < halfHeight;
}

void main() {
  ScreenData onto = push.onto.at[0];
  vec2 at = gl_FragCoord.xy / vec2(push.width, push.height);
  if (at.x < 0.125 || at.x > 0.875) {
    shown = vec4(onScreen(onto, bars[int(at.y * 7.0)]), 1.0);
    return;
  }

  // 0 to 1 in each third
  vec2 inThird = vec2((at.x - 0.125) / 0.75, fract(at.y * 3.0));
  vec3 light = vec3(0.0);
  if (at.y < 1.0 / 3.0) {
    float mark = floor(inThird.x * 5.0);
    if (isIn(vec2(fract(inThird.x * 5.0), inThird.y), 0.5, 0.25, 0.25)) light = vec3(0.0005 * exp2(mark));
  } else if (at.y < 2.0 / 3.0) {
    if (isIn(inThird, 0.5, 0.25, 0.4)) light = vec3((int(gl_FragCoord.y) & 1) == 0 ? 1.0 : 0.0);
    if (isIn(inThird, 0.5, 0.1, 0.2)) light = vec3(0.5);
  } else if (isIn(inThird, 0.5, 0.125, 0.4)) {
    // a square and a gap by turns, as those of the HGIG
    bool isPeak = (int(floor(inThird.x * 32.0)) + int(floor(inThird.y * 10.0))) % 2 == 0;
    if (!isPeak && onto.signal >= firstHdrSignal) {
      shown = vec4(hdrSignal(onto.signal, vec3(10000.0)), 1.0);
      return;
    }
    light = vec3(onto.headroom);
  }
  shown = vec4(onScreen(onto, light), 1.0);
}
