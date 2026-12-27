package me.kright.prostor.remote

import me.kright.prostor.engine.ProstorApp

import scala.collection.immutable.ArraySeq

/** `app.pixel` */
private[remote] object PixelTool {
  val x: RemoteParameter[Int] = RemoteParameter.whole("x", "pixels of the window from the left, 0 is the first", 0, 65535, isRequired = true)
  val y: RemoteParameter[Int] = RemoteParameter.whole("y", "pixels of the window from the top", 0, 65535, isRequired = true)

  def apply(app: ProstorApp): RemoteTool = RemoteTool("pixel",
    "The light of one pixel of the window in cd/m² (red green blue, before the exposure and the tone), how far it is, and where in the world, metres, y up. Ask it when the picture is black, white or " +
      "magenta: light that is there and is shown black is a matter of the exposure; 0 is a thing without light; `nan` or `inf` is a mistake of a shader. For scale: white paper in the sun 30 000, " +
      "a lit room 100, a street at night 1, moonlight 0.03. x and y are of `picture` without a view or a place.",
    ArraySeq(x, y))({ asked =>
      EngineTools.requirePixel(app, asked(x), asked(y))
      val seen = app.pixel(asked(x), asked(y))
      val white = 1 / app.exposure
      val shown = Math.max(seen.radiance.r, Math.max(seen.radiance.g, seen.radiance.b)) / white
      RemoteAnswer(s"$seen\n" + s"The exposure of now shows %.4g cd/m2 as white: the brightest of the three is %.3g of that.".formatLocal(java.util.Locale.ROOT, white, shown) +
        (if (seen.isBackground) "" else "\n`pick` tells which thing it is."))
    })
}
