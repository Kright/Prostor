package me.kright.prostor.nature.plant

import me.kright.prostor.nature.{PlantKind, Plants, WoodsLook}

import java.awt.Color
import java.awt.image.BufferedImage
import java.nio.file.Path
import javax.imageio.ImageIO

/** the pictures of the kinds, over blue */
@main def plantPictures(folder: String, names: String*): Unit = {
  for ((kind, _) <- WoodsLook.mixed if names.isEmpty || names.contains(kind.name)) {
    val began = System.nanoTime
    val painted = new PlantPainter(kind)
    val detail = Plants.details(kind)(0)
    val mesh = new PlantGrower(kind, 1, painted.outlines).mesh(detail, detail)
    val between = System.nanoTime
    new PlantViews(mesh, painted, kind.crownFrom * kind.height)
    println(s"${kind.name}: ${mesh.triangles.size / 3} triangles, painted in ${(between - began) / 1_000_000} ms, seen in ${(System.nanoTime - between) / 1_000_000} ms")
    for ((image, name) <- Array((painted.colors, "colors"), (painted.normals, "normals"))) {
      val over = new BufferedImage(image.getWidth, image.getHeight, BufferedImage.TYPE_INT_RGB)
      val graphics = over.createGraphics()
      graphics.setColor(new Color(150, 175, 205))
      graphics.fillRect(0, 0, image.getWidth, image.getHeight)
      graphics.drawImage(image, 0, 0, null)
      ImageIO.write(over, "png", Path.of(folder, s"${kind.name}-$name.png").toFile)
    }
  }
}
