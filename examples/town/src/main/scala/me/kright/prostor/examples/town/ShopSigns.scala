package me.kright.prostor.examples.town

import me.kright.prostor.model.{RawImage, Texture, Wrap}

import java.awt.image.BufferedImage
import java.awt.{Color, Font, RenderingHints}
import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** The boards of shops, one below another in one picture. */
object ShopSigns {
  val shops: ArraySeq[(name: String, trade: Trade)] = ArraySeq(
    ("Bäckerei", Trade.Bread), ("Buchhandlung", Trade.Books), ("Café Rosenhof", Trade.Cafe), ("Apotheke", Trade.Bottles),
    ("Uhrmacher", Trade.Clocks), ("Weinstube", Trade.Cafe), ("Blumen", Trade.Flowers), ("Antiquitäten", Trade.Clocks),
    ("Konditorei", Trade.Bread), ("Zum Goldenen Hahn", Trade.Cafe), ("Papierwaren", Trade.Books), ("Hutmacher", Trade.Clothes),
    ("Schneiderei", Trade.Clothes), ("Fahrräder", Trade.Bicycles), ("Gasthaus Linde", Trade.Cafe), ("Feinkost", Trade.Bottles))
  /** how many times wider than high one is */
  val shape = 8.0
  private val grounds = ArraySeq(0x2d4236, 0x3b2418, 0x26313f, 0x5a1f1c)
  private val letters = ArraySeq(0xe6c878, 0xefe6d2)

  def texture(using Arena): Texture = {
    val (width, height) = (512, 64)
    val image = BufferedImage(width, height * shops.size, BufferedImage.TYPE_INT_ARGB)
    val graphics = image.createGraphics()
    graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
    graphics.setFont(new Font(Font.SERIF, Font.BOLD, 44))
    for ((shop, i) <- shops.zipWithIndex) {
      graphics.setColor(new Color(grounds(i % grounds.size)))
      graphics.fillRect(0, i * height, width, height)
      graphics.setColor(new Color(letters(i % letters.size)))
      graphics.drawRect(4, i * height + 4, width - 9, height - 9)
      graphics.drawString(shop.name, (width - graphics.getFontMetrics.stringWidth(shop.name)) / 2, i * height + 46)
    }
    graphics.dispose()
    new Texture(RawImage("signs", width, height * shops.size)(image.getRGB), Wrap.Clamp, Wrap.Clamp, smooth = true)
  }
}
