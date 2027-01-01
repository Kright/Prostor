package me.kright.prostor.nature.plant

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.nature.WoodsPlan
import me.kright.prostor.vulkan.struct.GpuTexture
import me.kright.prostor.vulkan.{VulkanFormat, VulkanImage, VulkanImageInfo}

import java.lang.foreign.{MemorySegment, ValueLayout}
import scala.collection.mutable.ArrayBuffer

/** Which crowns stand where, for the ground to the horizon: the numbers of `WoodsPlan.crownsAt` in a picture that lies around the eye like a torus. What is not counted yet has the mean of the look. */
private[nature] final class CrownMap(app: ProstorApp) extends AutoCloseable {
  import app.given
  import CrownMap.*

  private val isAtOnce = app.headless != null && app.headless.loadsAtOnce
  private val image = new VulkanImage(VulkanImageInfo("nature/crowns", VulkanFormat.Rgba16Float, side, side))
  private var plan: WoodsPlan | Null = null
  /** by their places in the picture */
  private val tiles = new Array[CrownTile | Null](across * across)
  /** the nearest one last */
  private val wanted = ArrayBuffer.empty[CrownTile]
  private val making = ArrayBuffer.empty[CrownTile]
  private var firstColumn, firstRow = 0

  /** for `GroundView.crownMap` */
  val texture: GpuTexture = image.whole.texture

  /** Once a frame, before what reads it is drawn. */
  def follow(shown: WoodsPlan, x: Double, z: Double): Unit = {
    val column = Math.round(x / (tile * texel)).toInt - across / 2
    val row = Math.round(z / (tile * texel)).toInt - across / 2
    val isOther = plan ne shown
    if (isOther) begin(shown)
    if (isOther || column != firstColumn || row != firstRow) {
      firstColumn = column
      firstRow = row
      ask(shown, x / (tile * texel), z / (tile * texel))
    }
    if (isAtOnce) while (!isReady) {
      count(_.run())
      stand()
    } else {
      stand()
      count(app.executor.execute(_))
    }
  }

  def isReady: Boolean = wanted.isEmpty && making.isEmpty

  private def begin(shown: WoodsPlan): Unit = {
    plan = shown
    java.util.Arrays.fill(tiles.asInstanceOf[Array[AnyRef | Null]], null)
    making.clear()
    val mean = shown.crowns.nn
    val texel = Array(mean.r, mean.g, mean.b, 1.0).map(number => java.lang.Float.floatToFloat16(number.toFloat))
    app.device.uploads.writeImage(image)(to => for (i <- 0 until 4 * side * side) to.setAtIndex(ValueLayout.JAVA_SHORT, i, texel(i % 4)))
  }

  /** those that are not there, by a place in tiles */
  private def ask(shown: WoodsPlan, x: Double, z: Double): Unit = {
    wanted.clear()
    for (row <- firstRow until firstRow + across; column <- firstColumn until firstColumn + across) {
      val known = tiles(placeOf(column, row))
      if (known == null || known.column != column || known.row != row) wanted += new CrownTile(shown, column, row)
    }
    wanted.sortInPlaceBy(tile => -Math.hypot(tile.column + 0.5 - x, tile.row + 0.5 - z))
  }

  private inline def count(inline begin: CrownTile => Unit): Unit = while (making.length < atOnce && wanted.nonEmpty) {
    val next = wanted.remove(wanted.length - 1)
    tiles(placeOf(next.column, next.row)) = next
    making += next
    begin(next)
  }

  private def stand(): Unit = {
    var i = 0
    while (i < making.length) {
      val made = making(i)
      if (made.isMade) {
        // another one may have been asked for in its place
        if (tiles(placeOf(made.column, made.row)) eq made)
          app.device.uploads.fillPart(image, Math.floorMod(made.column, across) * tile, Math.floorMod(made.row, across) * tile, tile, tile)(to => MemorySegment.copy(made.halves, 0, to.segment, ValueLayout.JAVA_SHORT, to.offset, made.halves.length))
        making.remove(i)
      } else i += 1
    }
  }

  override def close(): Unit = {
    wanted.clear()
    making.clear()
    image.close()
  }
}


private[nature] object CrownMap {
  /** metres */
  inline val texel = 48.0
  /** texels along a side of a [[CrownTile]], 2 ms of work */
  inline val tile = 32
  /** tiles along the picture: it reaches 11.5 km from the eye, farther than the ground */
  private inline val across = 16
  inline val side = 512
  /** tiles that are counted at once */
  private inline val atOnce = 2

  private def placeOf(column: Int, row: Int): Int = Math.floorMod(row, across) * across + Math.floorMod(column, across)
}
