// gives: void main()
// takes: smoke_noise, smoke_noise_push, table
// the noise in w, its slope in xyz: 16 of the noise a period are 0 to 1
void main() {
  ivec3 texel = ivec3(gl_GlobalInvocationID);
  float side = float(gl_NumWorkGroups.x * gl_WorkGroupSize.x);
  vec3 at = (vec3(texel) + 0.5) / side;
  vec2 step = vec2(1.0 / side, 0.0);
  vec3 slope = vec3(smokeNoise(at + step.xyy) - smokeNoise(at - step.xyy), smokeNoise(at + step.yxy) - smokeNoise(at - step.yxy),
                    smokeNoise(at + step.yyx) - smokeNoise(at - step.yyx)) * (0.5 * side);
  imageStore(storages[push.layers.at[texel.z]], texel.xy, vec4(clamp(slope / 16.0 + 0.5, 0.0, 1.0), smokeNoise(at)));
}
