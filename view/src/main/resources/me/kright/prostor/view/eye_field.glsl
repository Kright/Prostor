// gives: bool isOn(EyeScreen screen, vec2 pixel, int layer); vec2 placeOnMap(vec3 ray); vec3 rayOf(EyeScreen screen, vec2 pixel); vec3 rayOnMap(vec2 at)

// The map of EyeField, by the angles of an eye.
vec3 rayOnMap(vec2 at) {
  return vec3(sin(at.x), sinh(at.y), cos(at.x));
}

vec2 placeOnMap(vec3 ray) {
  return vec2(atan(ray.x, ray.z), asinh(ray.y / length(ray.xz)));
}

// whether the display shows this pixel of the picture
bool isOn(EyeScreen screen, vec2 pixel, int layer) {
  vec2 inside = pixel - vec2(screen.x, screen.y);
  return screen.layer == layer && all(greaterThanEqual(inside, vec2(0.0))) && all(lessThanEqual(inside, vec2(screen.width, screen.height)));
}

vec3 rayOf(EyeScreen screen, vec2 pixel) {
  return screen.ray + pixel.x * screen.rayX + pixel.y * screen.rayY;
}
