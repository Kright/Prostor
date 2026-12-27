// gives: void main()
// takes: air, eye_tables, illuminance_push, sky_numbers, table

// lux of the whole sky by the normal of a surface: the sum over the table of what the eye sees, cut at the horizon as that is
void main() {
  ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
  if (any(greaterThanEqual(texel, skyIlluminanceSize))) return;

  SkyEye eye = push.eye.at[0];
  float elevation = skyPi * (float(texel.y) / float(skyIlluminanceSize.y - 1) - 0.5);
  vec3 normal = skyDirection(eye, float(texel.x) / float(skyIlluminanceSize.x), elevation + eye.dip);

  const int around = 64;
  const int rows = 32;
  vec3 sum = vec3(0.0);
  for (int y = 0; y < rows; y++) {
    float part = (float(y) + 0.5) / float(rows) * 2.0 - 1.0;
    float range = 0.5 * skyPi + (part < 0.0 ? -eye.dip : eye.dip);
    float above = skyAboveOf(eye, part);
    // of a texel: d(above) = 2 * range * |part| * d(part)
    float solid = cos(above - eye.dip) * 2.0 * range * abs(part) * (2.0 / float(rows)) * (2.0 * skyPi / float(around));
    for (int x = 0; x < around; x++) {
      SkyWay way = SkyWay(float(x) / float(around), above, part);
      vec3 direction = skyDirection(eye, way.around, above);
      sum += skySeen(push.seen, eye.linear, way, 1) * (max(dot(direction, normal), 0.0) * solid);
    }
  }
  imageStore(storages[push.target], texel, vec4(sum, 1.0));
}
