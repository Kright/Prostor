package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dTranslator}
import me.kright.prostor.view.TestCameras
import me.kright.prostor.model.*

import java.lang.foreign.{Arena, MemorySegment}
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** random parts of models */
object TestParts {
  /** @param lods each of a third of the triangles of the one before */
  def mesh(random: Random, name: String, vertexCount: Int = 50, triangleCount: Int = 27, lods: Int = 3, isColored: Boolean = false)(using Arena): Mesh = {
    val positions = PositionStream.allocate(vertexCount)
    val surface = SurfaceStream(noise(random, vertexCount * SurfaceStream.stride))
    for (i <- 0 until vertexCount) positions(i) = TestCameras.vector(random, 3).toPointUnsafe
    val indexCounts = ArraySeq.iterate(triangleCount, lods)(_ / 3).map(_ * 3)
    val indices = IndexStream.allocate(indexCounts.sum, vertexCount)
    for (i <- 0 until indices.size) indices(i) = random.nextInt(vertexCount)
    new Mesh(name, positions, surface, hasTangents = false,
      colors = if (isColored) ColorStream(noise(random, vertexCount * ColorStream.stride)) else null,
      indices, ArraySeq.tabulate(lods)(i => MeshLod(indexCounts.take(i).sum, indexCounts(i), error = i * 0.25)))
  }

  def image(random: Random, name: String, width: Int, height: Int, format: TexelFormat = TexelFormat.Rgba8, srgb: Boolean = false, levels: Int = 1)
           (using Arena): TexelImage = {
    new TexelImage(name, width, height, format, srgb, ArraySeq.tabulate(levels) { level =>
      noise(random, format.byteSize(Math.max(width >> level, 1), Math.max(height >> level, 1)).toInt)
    })
  }

  def texture(image: Image): Texture = new Texture(image, Wrap.Repeat, Wrap.Repeat, smooth = true)

  def motor(random: Random): Pga3dMotor = Pga3dTranslator.addVector(TestCameras.vector(random, 100)).geometric(TestCameras.rotor(random))

  def placement(random: Random): Placement = Placement(motor(random), scale = random.between(0.5, 2.0))

  def placements(random: Random, count: Int): FlatArray[Placement] = FlatArray.from(ArraySeq.fill(count)(placement(random)))

  def tree(random: Random, name: String, depth: Int, copiesAtMost: Int = 5)(parts: => ArraySeq[MeshPart]): Node = {
    val children = if (depth == 0) 0 else random.nextInt(4)
    Node(name, placement(random), parts,
      children = ArraySeq.tabulate(children)(i => tree(random, s"$name$i", depth - 1, copiesAtMost)(parts)),
      copies = if (random.nextInt(4) == 0) placements(random, random.between(1, copiesAtMost + 1)) else null)
  }

  /** a tree without parts, to be moved */
  def bare(root: Node, places: FlatArray[Placement]): SceneNode = SceneNode(root, places)((_, _) => ArraySeq.empty)

  def withDescendants(node: SceneNode): Seq[SceneNode] = node +: node.children.flatMap(withDescendants)

  /** where the object `i` of each part of `node` is, multiplied from the root anew */
  def standing(node: SceneNode, i: Int): Placement = {
    def ofStand(node: SceneNode, stand: Int): Placement = {
      val parent = node.parent
      if (parent == null) node.places(stand) else ofStand(parent, stand) * node.places(0)
    }

    val copies = node.copies
    if (copies == null) ofStand(node, i)
    else ofStand(node, i / copies.size) * copies(i % copies.size)
  }

  private def noise(random: Random, bytes: Int)(using Arena): MemorySegment = {
    val texels = new Array[Byte](bytes)
    random.nextBytes(texels)
    val memory = StreamMemory.allocate(bytes, stride = 1)
    memory.copyFrom(MemorySegment.ofArray(texels))
  }
}
