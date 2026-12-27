package me.kright.prostor.view

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.{VulkanFormat, VulkanSignal, VulkanTable, VulkanTargetFormats}
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** The shared functions of GLSL. */
object ViewGlsl {
  /** the textures, samplers and storage images of the device, by index */
  val table: GlslPiece = piece("table",
    "// gives: texture2D textures[]; texture2DArray arrays[]; sampler samplers[]; samplerShadow shadowSamplers[]; image2D storages[]\n" + VulkanTable.glsl)

  /** what a screen is sent */
  val signal: GlslPiece = piece("signal",
    "// gives: const int firstHdrSignal; vec3 fromSrgb(vec3 code); vec3 hdrSignal(int signal, vec3 nits); vec3 pageSignal(int signal, vec3 code, float paper); vec3 toSrgb(vec3 light)\n" +
      VulkanSignal.glsl)

  /** the last line of every shader that writes a picture, and its reverse */
  val light: GlslPiece = piece("light",
    s"""// gives: vec3 toFrame(vec3 nits, float scale); vec3 fromFrame(vec3 stored, float scale); vec3 inFormat(vec3 stored)
      |${VulkanTargetFormats.glsl.trim}
      |// The nearest that B10G11R11F holds: 6 bits of mantissa in red and green, 5 in blue. Cards cut off the rest, which darkens.
      |vec3 nearestPacked(vec3 stored) {
      |  // under 2^-14 all steps are equal, as they are up to twice that
      |  const float least = 1.0 / 16384.0;
      |  vec3 shift = mix(vec3(0.0), vec3(least), lessThan(stored, vec3(least)));
      |  uvec3 halfOfStep = uvec3(1u << 16, 1u << 16, 1u << 17);
      |  uvec3 bits = floatBitsToUint(stored + shift) + halfOfStep;
      |  vec3 nearest = uintBitsToFloat(bits & ~(2u * halfOfStep - 1u)) - shift;
      |  // the RTX 4080 makes 0 of a NaN on this way, and a mistake must be seen
      |  return mix(nearest, stored, equal(floatBitsToUint(stored) & 0x7f800000u, uvec3(0x7f800000u)));
      |}
      |
      |// what the first colour of the pass holds nearest to it: for what is in its units already
      |vec3 inFormat(vec3 stored) {
      |  return colorFormat == ${VulkanFormat.B10G11R11Float.vk} ? nearestPacked(stored) : stored;
      |}
      |
      |// cd/m2 into what a picture stores; the clamp keeps the hue and leaves room for adding
      |vec3 toFrame(vec3 nits, float scale) {
      |  const float limit = 32000.0;
      |  vec3 stored = nits * scale;
      |  float largest = max(stored.r, max(stored.g, stored.b));
      |  if (largest > limit) stored *= limit / largest;
      |  return inFormat(stored);
      |}
      |
      |vec3 fromFrame(vec3 stored, float scale) {
      |  return stored / scale;
      |}
      |""".stripMargin)

  /** the other half of [[GpuPlaces]], and turning by a rotor */
  val places: GlslPiece = piece("places",
    """// gives: vec3 nearOrigin(ivec3 metres, vec3 inside, ivec3 origin); vec3 turned(vec4 rotor, vec3 v)
      |// metres from the origin of the frame; the difference is exact, only the sum rounds
      |vec3 nearOrigin(ivec3 metres, vec3 inside, ivec3 origin) {
      |  return vec3(metres - origin) + inside;
      |}
      |
      |// by a unit Pga3dRotor as pga3d stores it: s, xy, xz, yz
      |vec3 turned(vec4 rotor, vec3 v) {
      |  vec3 axis = vec3(-rotor.w, rotor.z, -rotor.y);
      |  return v + 2.0 * cross(axis, cross(axis, v) + rotor.x * v);
      |}
      |""".stripMargin)

  /** `GpuView`, `gl_ViewIndex` and what a pixel sees; `pixel` is `gl_FragCoord.xy` */
  val views: GlslPiece = new GlslPiece("views", ArraySeq(GpuStruct[GpuView]),
    """// gives: float pixelAngle(GpuView view, vec3 ray); vec3 rayAt(GpuView view, vec2 pixel); vec3 placeAt(GpuView view, vec2 pixel, float depth)
      |// gives: vec3 wayBegins(GpuView view, vec3 place)
      |#extension GL_EXT_multiview : require
      |
      |// one metre along the axis of the view
      |vec3 rayAt(GpuView view, vec2 pixel) {
      |  return view.ray + pixel.x * view.rayX + pixel.y * view.rayY;
      |}
      |
      |// steradians of a pixel that looks along the ray
      |float pixelAngle(GpuView view, vec3 ray) {
      |  vec3 pixel = cross(view.rayX, view.rayY);   // of the plane a metre before the eye
      |  float size = length(pixel);
      |  float cosine = abs(dot(pixel, ray)) / (size * length(ray));
      |  return size * cosine * cosine * cosine;
      |}
      |
      |// metres from the origin of the frame; the background, whose depth is 0, has no place
      |vec3 placeAt(GpuView view, vec2 pixel, float depth) {
      |  return view.eye + rayAt(view, pixel) * (view.near / (depth + view.far));
      |}
      |
      |// where the air before a place begins: at the eye, or at the glass of a mirror
      |vec3 wayBegins(GpuView view, vec3 place) {
      |  return mix(view.eye, place, min(view.begins / max((view.clip * vec4(place, 1.0)).w, view.near), 1.0));
      |}
      |""".stripMargin)

  /** For what is smaller than a pixel and must not vanish between the samples: two triangles over the four pixels nearest to it, thrown away in the vertex shader if it is
   * not seen. The rectangle is that of a display in the picture: x, y, width, height, pixels from the top left. */
  val points: GlslPiece = piece("points",
    """// gives: const vec4 pointNowhere; bool isPointSeen(vec4 rectangle, vec4 clip, out vec2 middle); vec2 pointCorner(vec4 rectangle, vec2 middle, int corner)
      |const vec4 pointNowhere = vec4(2.0, 2.0, 2.0, 1.0);
      |const vec2 pointCorners[6] = vec2[](vec2(0.0, 0.0), vec2(2.0, 0.0), vec2(0.0, 2.0), vec2(0.0, 2.0), vec2(2.0, 0.0), vec2(2.0, 2.0));
      |
      |// middle: where it is in the picture. What is nearer than the near plane is not seen: for a mirror that is behind its glass
      |bool isPointSeen(vec4 rectangle, vec4 clip, out vec2 middle) {
      |  middle = vec2(0.0);
      |  if (clip.w <= 0.0 || clip.z > clip.w) return false;
      |  middle = rectangle.xy + (0.5 + vec2(0.5, -0.5) * clip.xy / clip.w) * rectangle.zw;
      |  return all(greaterThanEqual(middle, rectangle.xy - 1.0)) && all(lessThanEqual(middle, rectangle.xy + rectangle.zw + 1.0));
      |}
      |
      |// of the triangles, 0 to 5, in the clip space over its w
      |vec2 pointCorner(vec4 rectangle, vec2 middle, int corner) {
      |  vec2 at = floor(middle - 0.5) + pointCorners[corner] - rectangle.xy;
      |  return (at / rectangle.zw * 2.0 - 1.0) * vec2(1.0, -1.0);
      |}
      |""".stripMargin)

  /** the look of a light that is smaller than a pixel: a star, a far lamp */
  val pointLight: GlslPiece = piece("point_light",
    """// gives: vec3 pointLight(vec3 nits, vec2 fromMiddle)
      |// `nits`: if one pixel had all of it. What a pixel gets whose middle is so many pixels away; four are asked, the nearest. Their shares make 1 and change evenly as the point moves
      |vec3 pointLight(vec3 nits, vec2 fromMiddle) {
      |  vec2 share = max(1.0 - abs(fromMiddle), 0.0);
      |  return nits * (share.x * share.y);
      |}
      |""".stripMargin)

  /** The fragment shader of such points, after a vertex shader that places the corners of [[points]]. */
  val pointLightFragment: GlslPiece = new GlslPiece("point_light.frag", ArraySeq.empty,
    """// gives: void main()
      |// takes: point_light
      |layout(location = 0) flat in vec2 middle;     // of the point in the picture, as `isPointSeen` gives it
      |layout(location = 1) flat in vec3 stored;     // its light as if one pixel had all of it, by `toFrame`
      |layout(location = 0) out vec4 color;
      |
      |void main() {
      |  color = vec4(pointLight(stored, gl_FragCoord.xy - middle), 0.0);
      |}
      |""".stripMargin, pointLight)

  /** `EyeScreen` and the map of an [[EyeField]] */
  val eyeField: GlslPiece = new GlslPiece("eye_field", ArraySeq(GpuStruct[EyeScreen]), GlslPiece.resource(ViewGlsl.getClass, "eye_field.glsl"))

  /** how what is in the air is kept for all displays: directions are texels, distances are slices. See [[SlicedEyeField]] */
  val eyeSlices: GlslPiece = new GlslPiece("eye_slices", ArraySeq(GpuStruct[EyeSlices]), GlslPiece.resource(ViewGlsl.getClass, "eye_slices.glsl"), eyeField, table)

  /** the other half of `OctahedralNormal` of `prostor-model` */
  val octahedral: GlslPiece = piece("octahedral",
    """// gives: vec3 unpackedNormal(uint bits); vec4 unpackedTangent(uint bits)
      |vec3 foldedOctahedron(vec2 square) {
      |  float z = 1.0 - abs(square.x) - abs(square.y);
      |  float behind = max(-z, 0.0);
      |  return normalize(vec3(square.x >= 0.0 ? square.x - behind : square.x + behind,
      |                        square.y >= 0.0 ? square.y - behind : square.y + behind, z));
      |}
      |
      |vec3 unpackedNormal(uint bits) {
      |  return foldedOctahedron(unpackSnorm2x16(bits));
      |}
      |
      |// w is the sign of the bitangent, w * cross(normal, tangent)
      |vec4 unpackedTangent(uint bits) {
      |  float x = unpackSnorm2x16(bits).x;
      |  float y = float(int(bits << 1) >> 17) / 16383.0;
      |  return vec4(foldedOctahedron(vec2(x, y)), (bits >> 31) != 0u ? -1.0 : 1.0);
      |}
      |""".stripMargin)

  /** [[octahedral]] back again, bit for bit what `OctahedralNormal` packs but for the last one; the length does not matter, and 0 becomes +z */
  val octahedralPacking: GlslPiece = piece("octahedral_packing",
    """// gives: uint packedNormal(vec3 direction); uint packedTangent(vec3 direction, uint before)
      |vec2 unfoldedOctahedron(vec3 direction) {
      |  vec3 at = direction / max(abs(direction.x) + abs(direction.y) + abs(direction.z), 1e-30);
      |  vec2 folded = 1.0 - abs(at.yx);
      |  return at.z >= 0.0 ? at.xy : vec2(at.x >= 0.0 ? folded.x : -folded.x, at.y >= 0.0 ? folded.y : -folded.y);
      |}
      |
      |uint packedNormal(vec3 direction) {
      |  return packSnorm2x16(unfoldedOctahedron(direction));
      |}
      |
      |// before: a packed tangent, whose sign of the bitangent stays
      |uint packedTangent(vec3 direction, uint before) {
      |  vec2 square = unfoldedOctahedron(direction);
      |  int y = int(round(clamp(square.y, -1.0, 1.0) * 16383.0));
      |  return (packSnorm2x16(vec2(square.x, 0.0)) & 0xFFFFu) | (uint(y) & 0x7FFFu) << 16 | (before & 0x80000000u);
      |}
      |""".stripMargin)

  /** What a surface makes of light. `reflectorOf` once for a pixel, then `reflectedLight` for each light and `reflectedSky`;
   * `widenedRoughness` where the normal is curved. */
  val brdf: GlslPiece = piece("brdf", GlslPiece.resource(ViewGlsl.getClass, "brdf.glsl"))

  private def piece(name: String, text: String): GlslPiece = new GlslPiece(name, ArraySeq.empty, text)
}
