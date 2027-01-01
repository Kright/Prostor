// gives: SurfacePoint stoodFor(SurfacePoint at); Surface standInSurface(SurfacePoint at, MaterialRow row)
// takes: surface

// where the thing is that this one stands for
SurfacePoint stoodFor(SurfacePoint at) {
  at.place.y += at.uv.x;
  return at;
}

// the alpha of a vertex makes its colour darker, by its square: of dark ones 8 bits are too few
Surface standInSurface(SurfacePoint at, MaterialRow row) {
  Surface s = standardSurface(at, row);
  s.color *= at.color.a * at.color.a;
  s.occlusion *= at.uv.y;
  return s;
}
