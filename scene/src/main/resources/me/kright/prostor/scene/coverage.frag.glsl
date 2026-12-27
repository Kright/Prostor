// gives: void main()
// takes: material_type, owned_in, passed_in, samples, scene_push, surface, surface_point
void main() {
  SurfacePoint at = surfacePoint(push.views.at[gl_ViewIndex]);
  MaterialRow row = push.materials.at[passed.material];
  gl_SampleMask[0] = samplesOf(ownedSamples(), coverageOf(surfaceOf(at, row).alpha, row.threshold));
}
