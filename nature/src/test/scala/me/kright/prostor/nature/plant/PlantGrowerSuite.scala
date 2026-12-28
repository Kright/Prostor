package me.kright.prostor.nature.plant

import me.kright.prostor.nature.{PlantKind, Plants, WoodsLook}
import org.scalatest.funsuite.AnyFunSuite

import java.awt.image.BufferedImage
import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

class PlantGrowerSuite extends AnyFunSuite {
  private val kinds = WoodsLook.mixed.map(_._1)

  /** the share of a picture of the whole plant that it covers */
  private def covered(kind: PlantKind, detail: PlantDetail, turn: Double): Double = {
    val painted = new PlantPainter(kind)
    val mesh = new PlantGrower(kind, 1, painted.outlines).mesh(detail)
    val colors = painted.colors.getRGB(0, 0, PlantAtlas.width, PlantAtlas.height, null, 0, PlantAtlas.width)
    val normals = painted.normals.getRGB(0, 0, PlantAtlas.width, PlantAtlas.height, null, 0, PlantAtlas.width)
    val seen, seenNormals = new BufferedImage(PlantAtlas.viewWidth, PlantAtlas.viewHeight, BufferedImage.TYPE_INT_ARGB)
    new PlantView(mesh, colors, normals, middle = 0.5 * kind.height, halfWidth = 1.3 * kind.crownRadius, halfHeight = 0.6 * kind.height, turn, rise = 0).write(seen, seenNormals, 0, 0)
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

    def places(shape: Int): ArraySeq[Double] = new PlantGrower(PlantKind.oak, shape, outlines).mesh(Plants.details(PlantKind.oak)(2)).places.map(_.x).to(ArraySeq)

    assert(places(1) == places(1) && places(1) != places(2))
  }

  test("a plant stands on its foot and is as high and as wide as its kind says") {
    for (kind <- kinds) {
      val places = new PlantGrower(kind, 1, new PlantPainter(kind).outlines).mesh(Plants.details(kind)(0)).places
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
