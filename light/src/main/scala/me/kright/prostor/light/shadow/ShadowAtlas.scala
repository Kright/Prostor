package me.kright.prostor.light.shadow

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.light.given
import me.kright.prostor.scene.ShadowImage
import me.kright.prostor.vulkan.{VulkanDevice, VulkanException}

/** Maps of shadows of many sizes in pages of [[ShadowTile.pageSide]], 8 MB each, made when a tile needs one. The first page left without
 * tiles is kept for the next need, others are freed: a tile that comes and goes makes no image each time. A tile of [[ShadowTile.largeSide]]
 * is an image of its own, 32 MB, in the room of four pages.
 *
 * Tiles of a page are drawn in one pass, `list.render(page.continued(list))`, each after `render.within(tile.x, tile.y, tile.side, tile.side)`.
 * A new tile holds what others have left: all are emptied by `render.clearDepth(0f)` before the first draw. One given back may be taken again
 * at once: lists submitted before have read it by the time it is drawn anew. */
private[light] final class ShadowAtlas(val label: String, val pageLimit: Int)(using VulkanDevice) extends AutoCloseable {
  val tiles: ShadowTilePool = new ShadowTilePool(label, pageLimit)
  private val pages = new Array[ShadowImage | Null](pageLimit)
  /** a page, or an image for a large tile */
  private var spare: ShadowImage | Null = null
  private var most = ShadowTile.largeSide
  private var itsRefusal: VulkanException | Null = null
  private var listsRefused = 0

  /** why there are fewer pages than [[pageLimit]]: the card had no memory for one, and is not asked until [[retry]]; null if there was */
  def refused: VulkanException | Null = itsRefusal

  /** of a tile: once the card has had no memory for a large one, that of a page */
  def mostSide: Int = most

  /** Once a list: there may be memory by now, and each [[ShadowAtlas.listsToRetry]] it is tried. */
  def retry(): Unit = if (itsRefusal != null && spare == null) {
    listsRefused += 1
    if (listsRefused % ShadowAtlas.listsToRetry == 0) {
      makeSpare(ShadowTile.pageSide)
      if (spare != null) {
        itsRefusal = null
        tiles.reopen()
      }
    }
  }

  /** makes an image if there is no tile without one */
  def hasRoom(side: Int): Boolean = {
    if (side > most || !tiles.hasRoom(side)) return false

    if (side == ShadowTile.largeSide) {
      if (!isSpare(side)) makeSpare(side)
      if (spare == null) most = ShadowTile.pageSide
      return spare != null
    }
    if (pages(tiles.pageFor(side)) == null && !isSpare(ShadowTile.pageSide)) {
      makeSpare(ShadowTile.pageSide)
      if (spare == null) for (page <- FastRange(pageLimit)) if (pages(page) == null && tiles.isEmpty(page)) tiles.shut(page)
    }
    tiles.hasRoom(side)
  }

  /** refused where [[hasRoom]] says no */
  def take(side: Int): ShadowTile = {
    if (!hasRoom(side)) tiles.refuse(side)
    val tile = tiles.take(side)
    if (pages(tile.page) == null) {
      pages(tile.page) = spare
      spare = null
    }
    tile
  }

  def give(tile: ShadowTile): Unit = {
    tiles.give(tile)
    if (tiles.isEmpty(tile.page)) {
      val emptied = pages(tile.page).nn
      pages(tile.page) = null
      if (spare == null) spare = emptied else emptied.close()
    }
  }

  /** the same image until the page has no tiles */
  def pageOf(tile: ShadowTile): ShadowImage = {
    val page = pages(tile.page)
    if (page == null) throw new IllegalArgumentException(s"$label: the tile ${tile.text} is not taken")
    page
  }

  /** of its images, the spare one too */
  def bytes: Long = {
    var sum = 0L
    foreachImage(image => sum += image.image.allocatedBytes)
    sum
  }

  override def close(): Unit = {
    foreachImage(_.close())
    java.util.Arrays.fill(pages.asInstanceOf[Array[AnyRef | Null]], null)
    spare = null
  }

  private def isSpare(side: Int): Boolean = {
    val image = spare
    image != null && image.side == side
  }

  /** in place of one of the other side */
  private def makeSpare(side: Int): Unit = {
    val other = spare
    spare = null
    if (other != null) other.close()
    try spare = new ShadowImage(s"$label/page", side) catch {
      case e: VulkanException => itsRefusal = e
    }
  }

  private inline def foreachImage(inline body: ShadowImage => Unit): Unit = {
    var i = 0
    while (i <= pageLimit) {
      val image = if (i < pageLimit) pages(i) else spare
      if (image != null) body(image)
      i += 1
    }
  }
}


private[light] object ShadowAtlas {
  /** a second or so */
  private inline val listsToRetry = 60
}
