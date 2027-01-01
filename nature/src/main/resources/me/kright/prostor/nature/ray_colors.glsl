// gives: void main()
// takes: scene_push, surface, nature_ground, nature_paint
// A pixel is a corner of a mesh for rays, and as wide as its cells: so the ground gives its mean there.

layout(location = 0) out vec4 colorAndSky;

void main() {
  RayTile tile = RayTileAt(push.own).at;
  GroundPaint paint = tile.paint.at[0];
  vec2 way = (floor(gl_FragCoord.xy) - vec2(0.0, tile.firstPixel)) * tile.cell;
  SurfacePoint at;
  at.origin = ivec3(tile.x, 0, tile.z);
  at.place = vec3(way.x, heightAt(paint.view, vec2(at.origin.xz) + way), way.y);
  at.normal = vec3(0.0, 1.0, 0.0);
  at.tangent = vec4(1.0, 0.0, 0.0, 1.0);
  at.uv = vec2(0.0);
  at.color = vec4(1.0);
  at.toEye = vec3(0.0, 1.0, 0.0);
  at.front = true;
  Surface s = groundSurface(at, tile.row, paint);
  colorAndSky = vec4(s.color, s.occlusion);
}
