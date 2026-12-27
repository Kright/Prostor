package me.kright.prostor.bench.world

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.examples.street.StreetModels
import me.kright.prostor.light.{Beam, Lamp, LampColor}
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** the few models that stand in many tiles */
object WorldKit {
  val trees: ArraySeq[String] = ArraySeq.tabulate(12)(i => s"tree-$i")
  val post = "post"
  /** the node of a post that shines downwards */
  val lens = "lens"

  val lamp: Lamp = Lamp(Beam.cone(candela = 900, inner = 0.9, outer = 1.35), LampColor.ofKelvin(2500), reach = 22)

  def models(using Arena): ArraySeq[(name: String, model: Model)] =
    trees.zipWithIndex.map((name, i) => (name = name, model = StreetModels.tree(new Random(100 + i)))).appended((name = post, model = postModel))

  private def postModel(using Arena): Model = {
    val pole = SolidMesh.box("pole", Pga3dAABB(Pga3dPoint(-0.06, 0, -0.06), Pga3dPoint(0.06, 6, 0.06)))
    // a lamp shines along +z of its node
    val glass = SolidMesh.box("glass", Pga3dAABB(Pga3dPoint(-0.18, -0.18, -0.05), Pga3dPoint(0.18, 0.18, 0.05)))
    new Model(Node(post, Placement.id, ArraySeq(MeshPart(pole, Material("steel", baseColor = LinearColor(0.2, 0.2, 0.22), metallic = 1, roughness = 0.5))),
      ArraySeq(Node(lens, down, ArraySeq(MeshPart(glass, Material("glow", baseColor = LinearColor.black, emission = LinearColor(4000, 2500, 1100)))), ArraySeq.empty))), ArraySeq.empty)
  }

  /** at the top of the pole, a quarter of a turn that takes +z to -y */
  private val down: Placement =
    Placement(Pga3dTranslator.addVector(Pga3dVector(0, 5.9, 0)).geometric(Pga3dRotor(s = Math.sqrt(0.5), xy = 0, xz = 0, yz = -Math.sqrt(0.5))))
}
