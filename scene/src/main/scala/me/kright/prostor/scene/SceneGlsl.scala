package me.kright.prostor.scene

import me.kright.prostor.view.{EnvironmentGlsl, ViewGlsl}
import me.kright.prostor.glsl.{CoveringProgram, GlslPiece}
import me.kright.prostor.scene.bones.BonesPass
import me.kright.prostor.scene.cull.{BlendedPass, ChosenVersion, CommandsPass, CullPass, MeshletShaders, DrawnObject, PyramidPass, StartsPass, VersionsPass}
import me.kright.prostor.scene.gpu.{MapHandle, ObjectExtra, RecordChanges, RecordChangesPush}
import me.kright.prostor.scene.pipeline.SceneBackground
import me.kright.prostor.scene.question.{ScenePickData, SceneViewData, ViewPainter}
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** The shaders that draw a scene, put together from the functions of a [[MaterialType]], of an `Environment` and of a
 * [[SceneLighting]]. */
object SceneGlsl {
  val push: GlslPiece = new GlslPiece("scene_push", ArraySeq(GpuStruct[ScenePush]), "// gives: ScenePush push\nlayout(push_constant) uniform Push { ScenePush push; };")

  /** `sampled` */
  val sampling: GlslPiece = piece("sampling", MapHandle.glsl, ViewGlsl.table)

  /** what the text of a surface sees: `SurfacePoint`, `Surface`, `standardSurface`, `mappedNormal`, `worldUv`, `sampled` */
  val surface: GlslPiece = piece("surface", sampling, MaterialRow.glsl)

  /** what the text of a movement sees: `VertexPoint`, `sampled` */
  val vertexPoint: GlslPiece = new GlslPiece("vertex_point", ArraySeq.empty,
    """// gives: struct VertexPoint
      |// places are in metres from `origin`, the origin of the frame; object: its number in the scene
      |struct VertexPoint { vec3 place; vec3 normal; vec2 uv; vec4 color; ivec3 origin; int object; };
      |""".stripMargin, sampling, MaterialRow.glsl)

  val unmoved: GlslPiece = new GlslPiece("unmoved", ArraySeq.empty,
    """// gives: vec3 movedPlace(inout VertexPoint at, MaterialRow row)
      |// takes: vertex_point
      |vec3 movedPlace(inout VertexPoint at, MaterialRow row) { return at.place; }
      |""".stripMargin, vertexPoint)

  /** `scenePosition` */
  val position: GlslPiece = piece("position", push, ViewGlsl.views, ViewGlsl.places, VertexPosition.glsl, DrawnObject.glsl)
  private val surfacePoint = piece("surface_point", passed("in"), ViewGlsl.views, surface)
  private val triangleOf = piece("triangle_of", surface)
  private val samples = piece("samples")

  /** What a [[SceneReflections]] lights by what it has met: `surfaceReflector`, `surfaceLight` */
  def surfaceLight(environment: GlslPiece, lighting: GlslPiece): GlslPiece = piece("surface_light", environment, lighting, ViewGlsl.brdf, surface, push)

  /** the light of what a pixel sees
   *
   * @param environment the functions of an `Environment` */
  def lit(environment: GlslPiece, lighting: SceneLighting, reflections: SceneReflections): GlslPiece = {
    val light = surfaceLight(environment, lighting.glsl)
    piece("lit", ViewGlsl.light, light, triangleOf, reflections.glsl(light, lighting.lensGlsl))
  }

  /** depth alone, of positions alone: opaque things whose type does not move them */
  def depth(isSwitching: Boolean): GlslPiece = piece("depth.vert", position, ownedOut(isSwitching))

  /** For all other pipelines, and for the depth of opaque things that move.
   *
   * @param lens [[SceneLighting.lensGlsl]] */
  def surfaceVertex(movedPlace: GlslPiece, lens: GlslPiece, isSwitching: Boolean): GlslPiece = {
    piece("surface.vert", passed("out"), position, VertexSurface.glsl, VertexColor.glsl, ObjectExtra.glsl, movedPlace, lens, ownedOut(isSwitching))
  }

  /** the samples that the depth of opaque things covers in the middle of a switch, after [[depth]] */
  val share: GlslPiece = piece("share.frag", samples, ownedIn(isSwitching = true))

  /** the same after [[surfaceVertex]]: validation asks who reads what that passes on */
  val shareOfSurface: GlslPiece = piece("share.frag", samples, ownedIn(isSwitching = true), passed("in"))

  /** the samples that the depth of a cut-out covers */
  def coverage(surfaceOf: GlslPiece, isSwitching: Boolean): GlslPiece = {
    piece("coverage.frag", surfacePoint, surfaceOf, samples, ownedIn(isSwitching))
  }

  /** The light of what the depth has already.
   *
   * @param isThin of [[MaterialVariant.Thin]] */
  def opaque(environment: GlslPiece, surfaceOf: GlslPiece, lit: GlslPiece, isSwitching: Boolean, isThin: Boolean): GlslPiece = {
    val ofThin = new GlslPiece(if (isThin) "of_thin" else "of_solid", ArraySeq.empty, s"// gives: const bool isOfThin\nconst bool isOfThin = $isThin;\n")
    piece("opaque.frag", surfacePoint, triangleOf, surfaceOf, lit, EnvironmentGlsl.throughAir(environment), coverOwned(isSwitching), ofThin)
  }

  /** for `VulkanBlend.Premultiplied` */
  def blended(surfaceOf: GlslPiece, lit: GlslPiece): GlslPiece = piece("blended.frag", surfacePoint, surfaceOf, lit)

  /** of [[MaterialVariant.Tinted]], for `VulkanBlend.PremultipliedByChannel` */
  def tinted(surfaceOf: GlslPiece, lit: GlslPiece): GlslPiece = piece("tinted.frag", surfacePoint, surfaceOf, lit)

  /** as [[surfaceVertex]], and it tells which object it is */
  def viewedVertex(movedPlace: GlslPiece, isSwitching: Boolean): GlslPiece =
    piece("surface.vert", passed("out"), position, VertexSurface.glsl, VertexColor.glsl, ObjectExtra.glsl, movedPlace, PlainLighting.lensGlsl, viewedOut(isSwitching))

  /** What rays bring to a pixel, for a [[SceneView]]
   *
   * @param reflections of the type of the material, which may send none */
  def raysViewed(environment: GlslPiece, lighting: SceneLighting, reflections: SceneReflections): GlslPiece = {
    if (reflections.sendsRays) {
      val light = surfaceLight(environment, lighting.glsl)
      piece("rays_viewed", light, ViewGlsl.brdf, triangleOf, reflections.glsl(light, lighting.lensGlsl))
    } else new GlslPiece("rays_none", ArraySeq.empty,
      """// gives: vec4 raysViewed(uvec2 reflections, Surface s, SurfacePoint at)
        |// takes: surface
        |vec4 raysViewed(uvec2 reflections, Surface s, SurfacePoint at) { return vec4(0.0); }
        |""".stripMargin, surface)
  }

  /** the numbers of a [[SceneView]], of what is not blended
   *
   * @param rays [[raysViewed]] */
  def view(surfaceOf: GlslPiece, lighting: SceneLighting, rays: GlslPiece, hasBarycentrics: Boolean, isSwitching: Boolean): GlslPiece = {
    val solid = new GlslPiece("over_nothing", ArraySeq.empty,
      """// gives: const bool isOver; float viewedOpacity(Surface s, MaterialRow row)
        |// takes: surface
        |const bool isOver = false;
        |float viewedOpacity(Surface s, MaterialRow row) { return 1.0; }
        |""".stripMargin, surface)
    viewOf(surfaceOf, lighting, rays, hasBarycentrics, isSwitching, solid)
  }

  /** the same of markings and of what is blended */
  def viewOver(surfaceOf: GlslPiece, lighting: SceneLighting, rays: GlslPiece, hasBarycentrics: Boolean): GlslPiece = {
    val over = new GlslPiece("over_solid", ArraySeq.empty,
      """// gives: const bool isOver; float viewedOpacity(Surface s, MaterialRow row)
        |// takes: material_row, surface, surface_point
        |const bool isOver = true;
        |float viewedOpacity(Surface s, MaterialRow row) { return isBlended(row) ? s.alpha : isCutOut(row) ? coverageOf(s.alpha, row.threshold) : 1.0; }
        |""".stripMargin, surfacePoint)
    viewOf(surfaceOf, lighting, rays, hasBarycentrics, isSwitching = false, over)
  }

  /** which object a pixel shows, for a [[ScenePick]] */
  def pick(surfaceOf: GlslPiece): GlslPiece = piece("pick.frag", surfacePoint, surfaceOf, ScenePickData.glsl, viewedIn, ViewGlsl.table)

  /** All of a scene whose materials are standard, to read them.
   *
   * @param environment the functions of an `Environment` */
  def shaders(environment: GlslPiece, lighting: SceneLighting = PlainLighting, reflections: SceneReflections = SkyReflections): ArraySeq[GlslPiece] = {
    val standard = MaterialType.standard
    val lit = this.lit(environment, lighting, reflections)
    val variants = ArraySeq(false, true).flatMap { isSwitching =>
      ArraySeq(depth(isSwitching), surfaceVertex(standard.movedPlace, PlainLighting.lensGlsl, isSwitching), coverage(standard.surface, isSwitching),
        opaque(environment, standard.surface, lit, isSwitching, isThin = false), opaque(environment, standard.surface, lit, isSwitching, isThin = true))
    }
    val culling = ArraySeq(VersionsPass.shader(new LodByError(pixels = 1)), CullPass.shader, CullPass.ofShown, CullPass.ofUncovered, PyramidPass.shader, StartsPass.shader, CommandsPass.shader,
      BlendedPass.shader, BonesPass.shader, ShadowCuller.shader, MeshletShaders.count, MeshletShaders.batches, MeshletShaders.cull, MeshletShaders.cullUncovered, MeshletShaders.commands, CommandsPass.withMeshlets)
    val ofReady = if (reflections.sendsRays) ArraySeq(VersionsPass.amongReady(new LodByError(pixels = 1))) else ArraySeq.empty[GlslPiece]
    val others = ArraySeq(share, shareOfSurface, blended(standard.surface, lit), tinted(standard.surface, lit), CoveringProgram.vertex, SceneBackground.fragment(environment),
      RecordChanges.shader(GpuStruct.derived[RecordChangesPush[MaterialRow]]), RecordChanges.shader(GpuStruct.derived[RecordChangesPush[LodVersion]]),
      RecordChanges.shader(GpuStruct.derived[RecordChangesPush[VersionMeshlets]]))
    val rays = raysViewed(environment, lighting, reflections)
    val views = for (isSwitching <- ArraySeq(false, true); piece <- ArraySeq(viewedVertex(standard.movedPlace, isSwitching), view(standard.surface, lighting, rays, hasBarycentrics = true, isSwitching))) yield piece
    val otherViews = ArraySeq(viewOver(standard.surface, lighting, rays, hasBarycentrics = true), viewOver(standard.surface, PlainLighting, rays, hasBarycentrics = false), ViewPainter.fragment, pick(standard.surface))
    // the depth is drawn without the light
    val litVertices = for (isSwitching <- ArraySeq(false, true) if !(lighting eq PlainLighting)) yield surfaceVertex(standard.movedPlace, lighting.lensGlsl, isSwitching)
    variants ++ litVertices ++ views ++ otherViews ++ culling ++ ofReady ++ others
  }

  private def viewOf(surfaceOf: GlslPiece, lighting: SceneLighting, rays: GlslPiece, hasBarycentrics: Boolean, isSwitching: Boolean, over: GlslPiece): GlslPiece = {
    val ofLight = lighting.viewGlsl
    piece("view.frag", surfacePoint, triangleOf, surfaceOf, SceneViewData.glsl, ChosenVersion.glsl, viewedIn, coverOwned(isSwitching), trianglePixels(hasBarycentrics), over,
      if (ofLight == null) unlitView else ofLight, rays, ViewGlsl.light)
  }

  private val unlitView = new GlslPiece("view_unlit", ArraySeq.empty,
    """// gives: vec3 sunMapsAt(uvec2 light, vec3 place); int lampsAt(uvec2 light, vec3 place)
      |vec3 sunMapsAt(uvec2 light, vec3 place) { return vec3(0.0, 0.0, 1.0); }
      |int lampsAt(uvec2 light, vec3 place) { return 0; }
      |""".stripMargin)

  private def trianglePixels(hasBarycentrics: Boolean): GlslPiece = {
    if (hasBarycentrics) piece("triangle_pixels")
    else new GlslPiece("triangle_unknown", ArraySeq.empty, "// gives: vec2 trianglePixels()\nvec2 trianglePixels() { return vec2(1.0, 0.0); }\n")
  }

  /** from the vertices to the pixels */
  private def passed(direction: String): GlslPiece = new GlslPiece(s"passed_$direction", ArraySeq.empty,
    s"""// gives: Passed passed
       |layout(location = 0) $direction Passed {
       |  vec3 place;
       |  vec3 normal;
       |  vec4 tangent;
       |  vec2 uv;
       |  vec4 color;
       |  flat int material;
       |  flat vec3 emission;     // a factor
       |} passed;
       |""".stripMargin)

  /** which of two versions a pixel of a switch is of */
  val shownSide: GlslPiece = new GlslPiece("shown_side", ArraySeq.empty,
    """// gives: const int sideOfWhole; const int sideOfFiner; const int sideOfCoarser; int shownSide
      |const int sideOfWhole = 0;
      |const int sideOfFiner = 1;
      |const int sideOfCoarser = 2;
      |int shownSide = sideOfWhole;
      |""".stripMargin)

  // The samples of a pixel that a version has go from the vertices to the pixels in the variants for a switch alone. There gl_SampleMask is
  // written for every pixel: what a shader leaves out of it is undefined.
  private def ownedOut(isSwitching: Boolean): GlslPiece = new GlslPiece(variant("owned_out", isSwitching), ArraySeq.empty,
    if (!isSwitching) "// gives: void passOwnedSamples(DrawnObject drawn)\nvoid passOwnedSamples(DrawnObject drawn) {}\n"
    else """// gives: void passOwnedSamples(DrawnObject drawn)
      |// takes: drawn_object, scene_push
      |layout(location = 7) flat out ivec2 owned;
      |void passOwnedSamples(DrawnObject drawn) { owned = samplesOwnedBy(gl_InstanceIndex, drawn, push.samples); }
      |""".stripMargin, push, DrawnObject.glsl)

  /** [[ownedOut]] with the object */
  private def viewedOut(isSwitching: Boolean): GlslPiece = new GlslPiece(variant("viewed_out", isSwitching), ArraySeq.empty,
    s"""// gives: void passOwnedSamples(DrawnObject drawn)
       |// takes: drawn_object${if (isSwitching) ", scene_push" else ""}
       |layout(location = 8) flat out ivec2 viewed;
       |${if (isSwitching) "layout(location = 7) flat out ivec2 owned;" else ""}
       |void passOwnedSamples(DrawnObject drawn) {
       |  viewed = ivec2(objectOf(drawn), isCoarser(gl_InstanceIndex) ? 1 : 0);
       |  ${if (isSwitching) "owned = samplesOwnedBy(gl_InstanceIndex, drawn, push.samples);" else ""}
       |}
       |""".stripMargin, push, DrawnObject.glsl)

  private val viewedIn = new GlslPiece("viewed_in", ArraySeq.empty,
    """// gives: int viewedObject(); bool isViewedCoarser()
      |layout(location = 8) flat in ivec2 viewed;
      |int viewedObject() { return viewed.x; }
      |// of the two versions of a switch
      |bool isViewedCoarser() { return viewed.y != 0; }
      |""".stripMargin)

  private def ownedIn(isSwitching: Boolean): GlslPiece = new GlslPiece(variant("owned_in", isSwitching), ArraySeq.empty,
    if (!isSwitching) "// gives: ivec2 ownedSamples()\n// takes: scene_push\nivec2 ownedSamples() { return ivec2(0, push.samples); }\n"
    else """// gives: ivec2 ownedSamples()
      |layout(location = 7) flat in ivec2 owned;
      |ivec2 ownedSamples() { return owned; }
      |""".stripMargin, push)

  private def coverOwned(isSwitching: Boolean): GlslPiece = {
    if (!isSwitching) new GlslPiece(variant("cover_owned", isSwitching), ArraySeq.empty, "// gives: void coverOwnedSamples()\nvoid coverOwnedSamples() {}\n")
    else new GlslPiece(variant("cover_owned", isSwitching), ArraySeq.empty,
      """// gives: void coverOwnedSamples()
        |// takes: owned_in, samples, shown_side
        |layout(early_fragment_tests) in;
        |void coverOwnedSamples() {
        |  gl_SampleMask[0] = samplesOf(ownedSamples(), 1.0);
        |  shownSide = ownedSamples().x == 0 ? sideOfFiner : sideOfCoarser;
        |}
        |""".stripMargin, samples, ownedIn(isSwitching), shownSide)
  }

  /** another text has another name, for a replacement of one is none of the other */
  private def variant(name: String, isSwitching: Boolean): String = if (isSwitching) s"${name}_switching" else name

  private def piece(name: String, uses: GlslPiece*): GlslPiece = {
    new GlslPiece(name, ArraySeq.empty, GlslPiece.resource(SceneGlsl.getClass, s"$name.glsl"), uses*)
  }
}
