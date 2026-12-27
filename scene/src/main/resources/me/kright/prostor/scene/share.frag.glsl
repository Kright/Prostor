// gives: void main()
// takes: owned_in, samples
void main() {
  gl_SampleMask[0] = samplesOf(ownedSamples(), 1.0);
}
