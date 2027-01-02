package me.kright.prostor.nature.plant

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{LinearColor, Uv}
import me.kright.prostor.nature.{PlantHabit, PlantKind, Plants, WoodsLook}
import org.scalatest.funsuite.AnyFunSuite

import java.awt.image.BufferedImage
import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.{Random, Using}

class PlantGrowerSuite extends AnyFunSuite {
  private val kinds = WoodsLook.mixed.map(_._1)

  /** the share of a picture of the whole plant that it covers */
  private def covered(kind: PlantKind, detail: PlantDetail, turn: Double): Double = {
    val painted = new PlantPainter(kind)
    val mesh = new PlantGrower(kind, 1, painted.outlines).mesh(detail, detail)
    val colors = painted.colors.getRGB(0, 0, PlantAtlas.width, PlantAtlas.height, null, 0, PlantAtlas.width)
    val normals = painted.normals.getRGB(0, 0, PlantAtlas.width, PlantAtlas.height, null, 0, PlantAtlas.width)
    val seen, seenNormals = new BufferedImage(PlantAtlas.viewWidth, PlantAtlas.viewHeight, BufferedImage.TYPE_INT_ARGB)
    new PlantView(mesh, colors, normals, middle = 0.5 * kind.height, halfWidth = 1.3 * kind.crownRadius, halfHeight = 0.6 * kind.height, turn, rise = 0, crownFrom = 0).write(seen, seenNormals, 0, 0)
    val alphas = seen.getRGB(0, 0, seen.getWidth, seen.getHeight, null, 0, seen.getWidth)
    alphas.map(_ >>> 24).sum / 255.0 / alphas.length
  }

  test("each version of a plant has fewer triangles than the one before, down to the four of its pictures") {
    for (kind <- kinds) Using.resource(Arena.ofShared()) { arena =>
      val mesh = Plants.model(kind)(using arena).root.parts(0).mesh
      val counts = mesh.lods.map(_.indexCount / 3)
      info(s"${kind.name}: ${counts.mkString(", ")}")
      assert(counts.size == 4 && counts.last == 4 && counts(0) < 25_000)
      for ((finer, coarser) <- counts.zip(counts.tail)) assert(coarser < 0.75 * finer, kind.name)
    }
  }

  private def versions(kind: PlantKind): ArraySeq[PlantMesh] = {
    val grower = new PlantGrower(kind, 1, new PlantPainter(kind).outlines)
    val details = Plants.details(kind)
    details.zip(details.tail :+ details.last).map(grower.mesh)
  }

  private def isLeaf(mesh: PlantMesh, i: Int): Boolean = mesh.uvs(i).v > PlantAtlas.leavesFrom || mesh.uvs(i).u > 0.5

  test("each twig and fan of a version is one of the version before, at its place, in its colour and lit as it") {
    for (kind <- kinds; (finer, coarser) <- versions(kind).zip(versions(kind).tail)) {
      def rounded(place: Pga3dPoint, normal: Pga3dVector, color: LinearColor): IndexedSeq[Long] =
        Array(place.x, place.y, place.z, normal.x, normal.y, normal.z, color.r, color.g, color.b).map(x => Math.round(x * 1e5)).toIndexedSeq

      val before = finer.places.indices.filter(isLeaf(finer, _)).map(i => rounded(finer.goals(i), finer.normals(i), finer.colors(i))).toSet
      val after = coarser.places.indices.filter(isLeaf(coarser, _)).map(i => rounded(coarser.places(i), coarser.normals(i), coarser.colors(i)))
      assert(after.nonEmpty && after.forall(before), kind.name)
    }
  }

  /** of trunks and boughs, by `places` of the mesh or its goals */
  private def rings(mesh: PlantMesh, places: Int => Pga3dPoint): IndexedSeq[(middle: Pga3dPoint, radius: Double)] = {
    val wood = mesh.places.indices.filter(!isLeaf(mesh, _))
    val starts = wood.indices.filter(k => mesh.uvs(wood(k)).u == PlantAtlas.bark(0, 0).u) :+ wood.size
    for ((from, to) <- starts.zip(starts.tail)) yield {
      // the last point is the first again
      val ring = (from until to - 1).map(k => places(wood(k)))
      val middle = Pga3dPoint(ring.map(_.x).sum / ring.size, ring.map(_.y).sum / ring.size, ring.map(_.z).sum / ring.size)
      (middle, ring.map(place => (place - middle).norm).sum / ring.size)
    }
  }

  test("each ring of a trunk or a bough of a version is one of the version before, and as thick") {
    for (kind <- kinds; (finer, coarser) <- versions(kind).zip(versions(kind).tail)) {
      val before = rings(finer, finer.goals(_))
      for (ring <- rings(coarser, coarser.places(_))) {
        val same = before.filter(other => (other.middle - ring.middle).norm < 0.01 + 0.1 * ring.radius)
        // the foot of a trunk is not round, and fewer corners show another mean of it
        val isAsThick = same.exists(other => Math.abs(other.radius / ring.radius - 1) < (if (ring.middle.y < 0.1 * kind.height) 0.35 else 0.01))
        assert(isAsThick, s"${kind.name}: $ring")
      }
    }
  }

  test("what is not in the next version has shrunk to nothing before it, and a twig that stays grows less than 2.5 times") {
    for (kind <- kinds if kind.habit != PlantHabit.Spruce; (finer, detail) <- versions(kind).zip(Plants.details(kind))) {
      val leaves = finer.places.indices.filter(isLeaf(finer, _)).grouped(6).toArray

      def size(of: IndexedSeq[Pga3dPoint]): Double = of.map(place => (place - of.head).norm).max

      val growths = leaves.map(twig => size(twig.map(finer.goals(_))) / size(twig.map(finer.places(_))))
      assert(growths.forall(growth => growth < 1e-9 || growth >= 1 - 1e-9 && growth < 2.5), s"${kind.name}, $detail")
    }
  }

  test("a corner tells its version and its way, and its uv stays within two texels") {
    val ways = new PlantWays(ofLeaves = 2, ofWood = 0.1)
    val random = new Random(1)

    // as `plantWay` of the shader does, in its floats
    def told(uv: Uv): (version: Int, way: Array[Double]) = {
      val (u, v) = ((uv.u.toFloat * 16777216f).toInt, (uv.v.toFloat * 16777216f).toInt)
      val code = u % (1 << 15) | v % (1 << 14) << 15
      (code & 3, Array(2, 11, 20).map(shift => ((code >> shift & 511) - 256) / 255.0))
    }

    for (_ <- 0 until 10_000) {
      val isLeaf = random.nextBoolean()
      val at = if (isLeaf) PlantAtlas.leafy(random.nextInt(2), random.nextDouble(), random.nextDouble()) else PlantAtlas.bark(random.nextDouble(), random.nextDouble())
      val longest = if (isLeaf) ways.ofLeaves else ways.ofWood
      val way = Array.fill(3)(random.between(-longest, longest))
      val version = random.nextInt(3)
      val uv = ways.uv(at, Pga3dVector(way(0), way(1), way(2)), version)
      assert(Math.abs(uv.u - at.u) * PlantAtlas.width <= 2 && Math.abs(uv.v - at.v) * PlantAtlas.height <= 2)
      assert((uv.v > PlantAtlas.leavesFrom) == isLeaf && uv.v > PlantAtlas.viewsTo)
      assert(told(uv).version == version)
      for (axis <- 0 until 3) assert(Math.abs(told(uv).way(axis) * longest - way(axis)) <= longest / 255)
    }
  }

  test("a crown covers as much of the sky in its poor versions as in the finest one") {
    for (kind <- kinds if kind != PlantKind.dead) {
      val finest = covered(kind, Plants.details(kind)(0), turn = 0.4)
      for (detail <- Plants.details(kind).tail) {
        val share = covered(kind, detail, turn = 0.4) / finest
        info(f"${kind.name}: $share%.2f")
        assert(share > 0.8 && share < 1.3, s"${kind.name}, $detail")
      }
    }
  }

  test("two shapes of a kind differ, and one shape is the same each time") {
    val outlines = new PlantPainter(PlantKind.oak).outlines

    def places(shape: Int): ArraySeq[Double] = new PlantGrower(PlantKind.oak, shape, outlines).mesh(Plants.details(PlantKind.oak)(2), Plants.details(PlantKind.oak)(2)).places.map(_.x).to(ArraySeq)

    assert(places(1) == places(1) && places(1) != places(2))
  }

  test("a plant stands on its foot and is as high and as wide as its kind says") {
    for (kind <- kinds) {
      val places = new PlantGrower(kind, 1, new PlantPainter(kind).outlines).mesh(Plants.details(kind)(0), Plants.details(kind)(1)).places
      val (height, wide) = (places.map(_.y).max, places.map(place => Math.hypot(place.x, place.z)).max)
      assert(height > 0.8 * kind.height && height < 1.15 * kind.height, s"${kind.name}: $height m high")
      assert(wide > 0.75 * kind.crownRadius && wide < 1.5 * kind.crownRadius + 0.5 * kind.twig, s"${kind.name}: $wide m wide")
    }
  }

  test("the outline of a twig holds all of its leaves, and leaves out a part of the empty square") {
    for (kind <- kinds if kind != PlantKind.dead) {
      val painted = new PlantPainter(kind)
      for ((outline, picture) <- painted.outlines.zipWithIndex) {
        val from = (PlantAtlas.leavesFrom * PlantAtlas.height).toInt
        var (inside, outside) = (0, 0)
        for (y <- 0 until PlantAtlas.cell; x <- 0 until PlantAtlas.cell if (painted.colors.getRGB(picture * PlantAtlas.cell + x, from + y) >>> 24) > 128) {
          val aside = (x + 0.5) / PlantAtlas.cell - 0.5
          val wide = (if (aside < 0) outline.left else outline.right).width((y + 0.5) / PlantAtlas.cell, outline.end)
          if (Math.abs(aside) <= wide) inside += 1 else outside += 1
        }
        val area = outline.left.area(outline.end) + outline.right.area(outline.end)
        info(f"${kind.name} $picture: $area%.2f of the square, $outside of ${inside + outside} texels are cut")
        assert(outside < 0.002 * inside && area < 0.9)
      }
    }
  }
}
