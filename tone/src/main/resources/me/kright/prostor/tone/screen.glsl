// gives: vec3 brokenOn(ScreenData screen); vec3 onScreen(ScreenData screen, vec3 light)
// takes: picture_light, signal, srgb

// Paper white and magenta, whatever is corrected: what is broken must be seen.
vec3 brokenOn(ScreenData screen) {
  return screen.signal >= firstHdrSignal ? hdrSignal(screen.signal, screen.paper * vec3(1.0, 0.0, 1.0)) : vec3(1.0, 0.0, 1.0);
}

// The last step before an image for a screen. `light` is what a tone leaves, 1 for white paper and up to screen.headroom; the corrections
// keep it there. A screen that corrects nothing changes no bit: all below multiplies by 1 or adds 0 then.
vec3 onScreen(ScreenData screen, vec3 light) {
  light -= (1.0 - screen.saturation) * (light - dot(light, luminance));
  light *= vec3(screen.red, screen.green, screen.blue);
  if (screen.perGamma != 1.0 || screen.black > 0.0) {
    vec3 code = toSrgb(max(light, 0.0) / screen.still);
    code = mix(pow(code, vec3(screen.perGamma)), code, greaterThan(code, vec3(1.0)));
    // the lift of ITU-R BT.2390
    vec3 left = 1.0 - min(code, 1.0);
    light = screen.still * fromSrgb(code + screen.black * (left * left) * (left * left));
  }
  light *= screen.paper;
  return screen.signal >= firstHdrSignal ? hdrSignal(screen.signal, light) : srgb(light);
}
