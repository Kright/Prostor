package me.kright.prostor.importer

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.model.*

import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.nio.file.{Files, Path}
import java.util.concurrent.atomic.AtomicInteger
import scala.collection.immutable.ArraySeq

/** A format of a program, in lines of text: a box a line, its name, width, height and depth; their colour is in a file beside it. */
final class TestBoxes(version: Int = 1, ending: String = ".boxes") {
  val reads = new AtomicInteger

  val reader: ModelReader = new ModelReader(version, ending)((file, files) => {
    reads.incrementAndGet()
    def text(of: Path): String = new String(files.read(of).toArray(JAVA_BYTE), "UTF-8")

    val color = text(TestBoxes.colorOf(file)).split(' ').map(_.toDouble)
    val paint = Material("paint", baseColor = LinearColor(color(0), color(1), color(2)))
    val parts = for ((line, number) <- text(file).linesIterator.zipWithIndex.to(ArraySeq)) yield line.split(' ') match {
      case Array(name, x, y, z) => MeshPart(SolidShape.Box.mesh(name, Pga3dVector(x.toDouble, y.toDouble, z.toDouble) * version), paint)
      case _ => throw new ModelException(file.toString, s"line ${number + 1}", s"'$line' is no box")
    }
    Model(Node("boxes", parts = parts))
  })
}


object TestBoxes {
  def write(file: Path, boxes: String = "crate 1 0.6 1\nlid 1.1 0.1 1.1", color: String = "0.8 0.1 0.05"): Path = {
    Files.createDirectories(file.getParent)
    Files.writeString(colorOf(file), color)
    Files.writeString(file, boxes)
  }

  def colorOf(file: Path): Path = file.resolveSibling("colour.txt")
}
