package me.kright.prostor.scene

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.model.{Material, MaterialSlot, Mesh}
import me.kright.prostor.scene.mirror.SeenGlass
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}

import scala.collection.immutable.ArraySeq

/** The material type `mirror`, which every scene knows. Its front reflects the world: `baseColor` is the share of light that comes back, 0.9 of a good
 * mirror, `metallic` is how clean it is. A radius is in metres of the world, 1.2 to 1.4 of a door mirror; hollow glasses are refused. */
object MirrorMaterial {
  val name = "mirror"
  /** the radius of what is not bent */
  val flat: Double = Double.PositiveInfinity
  private val across = "radiusAcross"
  private val up = "radiusUp"

  /** bent as the normals of the mesh say: along one side, along both, at any angle to them */
  def apply(material: Material): Material = of(material, Map.empty)

  /** a glass cut of a ball, whatever its mesh is */
  def apply(material: Material, radius: Double): Material = apply(material, radius, radius)

  /** @param radiusAcross along the width of the glass, see [[MirrorShape]]
   *  @param radiusUp     along its height */
  def apply(material: Material, radiusAcross: Double, radiusUp: Double): Material = of(material, Map(across -> radiusAcross, up -> radiusUp))

  /** null for a material that is no mirror
   *
   * @return bent as the mesh is, see [[MirrorParameters.bent]] */
  private[scene] def shapeOf(mesh: Mesh, material: Material): MirrorShape | Null = {
    val slot = material.slot
    if (slot == null || slot.name != name) return null

    val shape = MirrorShape.of(mesh)
    val least = parametersOf(slot, GpuAddress(0)).bent(shape).leastCurvature
    require(least > -MirrorShape.leastBend, s"${mesh.name} is a mirror hollow by its normals, of a radius of ${1 / -least} m: only flat and convex ones are drawn. " +
      "MirrorMaterial(material, radius = MirrorMaterial.flat) takes no notice of its normals")
    shape
  }

  private[scene] def typeOver(glasses: GpuAddress[SeenGlass]): MaterialType[MirrorParameters] = {
    MaterialType(name, GlslPiece.resource(MirrorMaterial.getClass, "mirror.glsl"), uses = ArraySeq(sampling), isTraced = true)((slot, _) => parametersOf(slot, glasses))
  }

  private def parametersOf(slot: MaterialSlot, glasses: GpuAddress[SeenGlass]): MirrorParameters =
    MirrorParameters(glasses, slot.numbers.getOrElse(across, Double.NaN).toFloat, slot.numbers.getOrElse(up, Double.NaN).toFloat)

  private def of(material: Material, radii: Map[String, Double]): Material = {
    val slot = MaterialSlot(name, radii, Map.empty)
    parametersOf(slot, GpuAddress(0))
    material.copy(metallic = 1, roughness = 0, slot = slot)
  }

  private val sampling = new GlslPiece("mirror_sampling", ArraySeq(GpuStruct[SeenGlass]),
    s"const float mirrorReach = ${MirrorView.reach};\nconst int mostGlasses = ${2 * SceneMirrors.most};\n" + GlslPiece.resource(MirrorMaterial.getClass, "mirror_sampling.glsl"),
    SceneGlsl.sampling)
}
