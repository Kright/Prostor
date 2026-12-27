package me.kright.prostor.importer

import me.kright.prostor.gltf.GltfReader
import me.kright.prostor.importer.leaves.{CutOutMasks, LeafFinder, LeafMaterial, ShownTriangles}
import me.kright.prostor.model.Model
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Files that `tools/models` fetches; without them the tests are cancelled. */
class FetchedModelsSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  private def fetched(name: String): Model = {
    val file = Path.of("../.tools/models").resolve(name)
    if (!Files.exists(file)) cancel(s"there is no $file, run tools/models")
    GltfReader.read(file)
  }

  test("NormalTangentMirrorTest: our tangents are those of the file at every corner") {
    val mesh = fetched("NormalTangentMirrorTest/NormalTangentMirrorTest.glb").root.children(0).parts(0).mesh
    val built = TangentBuilder.build(mesh)
    assert(mesh.hasTangents && mesh.indices.size == 15720)
    for (corner <- 0 until mesh.indices.size) {
      val (theirs, ours) = (mesh.indices(corner), built.indices(corner))
      assert(built.surface.bitangentSign(ours) == mesh.surface.bitangentSign(theirs))
      assert(built.surface.tangent(ours).antiDotI(mesh.surface.tangent(theirs)) > 0.99)
    }
  }

  for (name <- Vector("AlphaBlendModeTest/AlphaBlendModeTest.glb", "Lantern/Lantern.glb", "NegativeScaleTest/NegativeScaleTest.glb",
    "TextureTransformTest/TextureTransformTest.gltf", "ToyCar/ToyCar.glb", "TransmissionTest/TransmissionTest.glb")) {
    test(s"$name is prepared whole, with nothing left out") {
      val source = fetched(name)
      val prepared = TestExecutors.pool(threads = 7)(ModelImport.prepare(source, _))
      assert(prepared.notes == source.notes)
      for ((after, before) <- ModelAssertions.parts(prepared).zip(ModelAssertions.parts(source))) {
        MeshAssertions.assertSound(after.mesh)
        assert(after.mesh.hasTangents || after.material.normalMap == null)
        val (area, areaBefore) = (MeshAssertions.areaOf(after.mesh, lod = 0), MeshAssertions.areaOf(before.mesh, lod = 0))
        assert(Math.abs(area - areaBefore) <= 1e-9 * areaBefore)
        assert(ModelAssertions.textures(after.material).forall(texture => ModelAssertions.imageOf(texture).levels.size > 1))
      }
    }
  }

  test("the bounds of meshlets hold for scanned and modelled meshes too, needles of any shape among them") {
    val random = Random(7)
    val checked = for {
      name <- Vector("FlightHelmet/FlightHelmet.gltf", "ToyCar/ToyCar.glb", "Lantern/Lantern.glb", "island_tree_01/island_tree_01.gltf")
      mesh <- ModelAssertions.parts(fetched(name)).map(_.mesh).distinct
    } yield {
      val cut = VertexOrder.order(VertexMerger.merge(mesh), MeshletLimits.standard)
      MeshletAssertions.assertBallsHold(cut)
      MeshletAssertions.assertTurnedAwayAreUnseen(cut, random)
    }
    info(s"${checked.map(_.turned).sum} eyes from which a piece is turned away, ${checked.map(_.seenThroughNarrower).sum} that see a triangle where the cutoff is less by 4 steps")
    assert(checked.map(_.turned).sum > 10000)
  }

  test("island_tree_01: of all the meshes fetched only its leaves are foliage, and they get versions of a few pixels that show as the first does") {
    val tree = fetched("island_tree_01/island_tree_01.gltf").root.children(0).parts
    for (name <- Vector("ToyCar/ToyCar.glb", "FlightHelmet/FlightHelmet.gltf", "NormalTangentTest/NormalTangentTest.glb"); part <- ModelAssertions.parts(fetched(name))) {
      assert(!LeafFinder(ShownTriangles(part.mesh, WideIndices.of(part.mesh, lod = 0))).areThere, part.mesh)
    }
    assert(tree.map(part => LeafFinder(ShownTriangles(part.mesh, WideIndices.of(part.mesh, lod = 0))).areThere) == Vector(false, true, false))

    val leaves = MeshPreparer.prepare(tree(1).mesh, withTangents = false, leaves = LeafMaterial.of(ArraySeq(tree(1).material), CutOutMasks()))
    assert(leaves.lods.last.indexCount <= 3 * 128)
    for (lod <- Vector(4, 7, 10, 12)) {
      val shots = LeafShot.pairs(leaves, lod, LeafShot.views.take(3), isTwoSided = true, (_, _) => true)
      val coverage = shots.map(_._2.coverage).sum / shots.map(_._1.coverage).sum
      val light = shots.map(_._2.meanLight).sum / shots.map(_._1.meanLight).sum
      assert(Math.abs(coverage - 1) < 0.06 && Math.abs(light - 1) < 0.06, s"version $lod: coverage $coverage, light $light")
    }
  }
}
