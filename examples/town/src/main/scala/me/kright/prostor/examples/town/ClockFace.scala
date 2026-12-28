package me.kright.prostor.examples.town

import me.kright.prostor.model.{RawImage, Texture, Wrap}

import java.awt.geom.{AffineTransform, Ellipse2D, Rectangle2D}
import java.awt.image.BufferedImage
import java.awt.{Color, RenderingHints}
import java.lang.foreign.Arena

/** Of the church. It stands, at ten past ten. */
object ClockFace {
  private val side = 256

  def texture(using Arena): Texture = {
    val image = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB)
    val graphics = image.createGraphics()
    graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    graphics.setColor(new Color(0x6b5a34))
    graphics.fill(new Ellipse2D.Double(2, 2, side - 4, side - 4))
    graphics.setColor(new Color(0xf2ead6))
    graphics.fill(new Ellipse2D.Double(14, 14, side - 28, side - 28))
    graphics.setColor(new Color(0x20201c))
    val middle = AffineTransform.getTranslateInstance(side / 2.0, side / 2.0)

    /** @param turns of a circle, from above to the right */
    def bar(turns: Double, from: Double, to: Double, width: Double): Unit = {
      val turned = new AffineTransform(middle)
      turned.rotate(2 * Math.PI * turns)
      graphics.fill(turned.createTransformedShape(new Rectangle2D.Double(-width / 2, -to, width, to - from)))
    }

    for (hour <- 0 until 12) bar(hour / 12.0, 86, 106, if (hour % 3 == 0) 11 else 6)
    bar(10.0 / 60, -12, 92, 7)
    bar((10 + 1.0 / 6) / 12, -12, 62, 11)
    graphics.dispose()
    new Texture(RawImage("clock", side, side)(image.getRGB), Wrap.Clamp, Wrap.Clamp, smooth = true)
  }
}
