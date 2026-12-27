package me.kright.prostor.importer

import me.kright.prostor.model.*
import org.scalatest.Assertions

import java.lang.foreign.MemorySegment
import scala.collection.immutable.ArraySeq

object ModelAssertions extends Assertions {
  def parts(model: Model): ArraySeq[MeshPart] = {
    def of(node: Node): ArraySeq[MeshPart] = node.parts ++ node.children.flatMap(of)
    of(model.root)
  }

  def imageOf(texture: Texture | Null): TexelImage =
    texture.nn.image.asInstanceOf[TexelImage]

  def textures(material: Material): ArraySeq[Texture] =
    ArraySeq(material.baseColorMap, material.normalMap, material.surfaceMap, material.occlusionMap, material.emissionMap)
      .collect { case texture: Texture => texture } ++ slotTextures(material)

  def assertSameModel(actual: Model, expected: Model, clue: String): Unit = {
    assert(actual.notes == expected.notes, clue)
    assert(parts(actual).size == parts(expected).size, clue)
    for ((a, e) <- parts(actual).zip(parts(expected))) {
      assertSameMesh(a.mesh, e.mesh, clue)
      assert(withoutTextures(a.material) == withoutTextures(e.material), clue)
      assert(textures(a.material).size == textures(e.material).size, clue)
      for ((ours, theirs) <- textures(a.material).zip(textures(e.material))) assertSameImage(imageOf(ours), imageOf(theirs), clue)
    }
  }

  /** places, uses and names, and that parts share a mesh or a material where the others do */
  def assertSameTree(actual: Node, expected: Node): Unit = {
    val meshes = parts(new Model(actual, ArraySeq.empty)).map(_.mesh).zip(parts(new Model(expected, ArraySeq.empty)).map(_.mesh)).distinct
    assert(meshes.map(_._1).distinct.size == meshes.size && meshes.map(_._2).distinct.size == meshes.size)

    def same(a: Node, e: Node): Unit = {
      assert(a.name == e.name && a.place == e.place && a.parts.map(_.use) == e.parts.map(_.use) && a.children.size == e.children.size)
      assert(placesOf(a) == placesOf(e))
      a.children.zip(e.children).foreach(same(_, _))
    }

    same(actual, expected)
  }

  private def placesOf(node: Node): Vector[Placement] = {
    val copies = node.copies
    if (copies == null) Vector.empty else Vector.tabulate(copies.size)(copies(_))
  }

  def assertSameImage(actual: TexelImage, expected: TexelImage, clue: String): Unit = {
    def head(image: TexelImage) = (image.name, image.width, image.height, image.format, image.srgb)
    assert(head(actual) == head(expected), clue)
    assertSameBytes(actual.levels, expected.levels, s"$clue, $expected")
  }

  private def assertSameMesh(actual: Mesh, expected: Mesh, clue: String): Unit = {
    assert(actual.name == expected.name && actual.hasTangents == expected.hasTangents && actual.lods == expected.lods, clue)
    assert(firstMeshlets(actual) == firstMeshlets(expected), clue)
    assertSameBytes(streams(actual), streams(expected), s"$clue, $expected")
  }

  private def assertSameBytes(actual: ArraySeq[MemorySegment], expected: ArraySeq[MemorySegment], clue: String): Unit = {
    assert(actual.size == expected.size, clue)
    for ((a, e) <- actual.zip(expected)) assert(a.mismatch(e) == -1, clue)
  }

  def streams(mesh: Mesh): ArraySeq[MemorySegment] =
    ArraySeq(mesh.positions.memory, mesh.surface.memory, mesh.indices.memory) ++
      (if (mesh.colors != null) ArraySeq(mesh.colors.memory) else ArraySeq.empty[MemorySegment]) ++
      (if (mesh.meshlets != null) ArraySeq(mesh.meshlets.pieces.memory) else ArraySeq.empty[MemorySegment])

  /** none for a mesh that is not cut */
  private def firstMeshlets(mesh: Mesh): ArraySeq[Int] = if (mesh.meshlets != null) mesh.meshlets.firsts else ArraySeq.empty

  private def slotTextures(material: Material): ArraySeq[Texture] =
    if (material.slot == null) ArraySeq.empty else ArraySeq.from(material.slot.maps.toVector.sortBy(_._1).map(_._2.texture))

  def withoutTextures(material: Material): Material =
    material.copy(baseColorMap = null, normalMap = null, surfaceMap = null, occlusionMap = null, emissionMap = null,
      slot = if (material.slot == null) null else material.slot.copy(maps = Map.empty))
}
