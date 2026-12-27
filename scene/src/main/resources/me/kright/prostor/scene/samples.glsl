// gives: int samplesOf(ivec2 owned, float covered)

// The samples of a version that has those of a pixel from owned.x on, before owned.y, where so large a share of the pixel is covered. They
// are the same for a share whatever the driver, and two versions that cover alike take together as many as one of them alone would.
int samplesOf(ivec2 owned, float covered) {
  ivec2 before = ivec2(covered * vec2(owned) + 0.5);
  return ((1 << (before.y - before.x)) - 1) << owned.x;
}
