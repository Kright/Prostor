package me.kright.prostor.importer

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.nio.file.{Files, Path}
import java.util.concurrent.atomic.AtomicInteger
import scala.collection.immutable.ArraySeq

/** A file in a format of a program: a line for each of its models, a name and a side in metres. All of them have the same images and one mesh that is the same. */
final class TestShelf(val file: Path) {
  val reads = new AtomicInteger

  /** @param version makes the model as many times larger: what another reader reads */
  def source(key: String, version: Int = 1): ModelSource = ModelSource(key, version, file) { files =>
    reads.incrementAndGet()
    TestShelf.model(key, TestShelf.sideOf(new String(files.read(file).toArray(JAVA_BYTE), "UTF-8"), key) * version)
  }
}


object TestShelf {
  def write(file: Path, things: (String, Double)*): TestShelf = {
    Files.createDirectories(file.getParent)
    Files.writeString(file, things.map((name, side) => s"$name $side\n").mkString)
    new TestShelf(file)
  }

  def model(name: String, side: Double)(using Arena): Model = {
    val pixels = TestImages.noise(16, 16, seed = 3)
    val paint = Material("paint", baseColorMap = Texture(TestImages.raw("paint", pixels), Wrap.Repeat, Wrap.Repeat, smooth = true),
      slot = MaterialSlot("lacquer", Map("coats" -> 2.0), Map("mask" -> SlotMap(Texture(TestImages.raw("mask", pixels), Wrap.Clamp, Wrap.Clamp, smooth = false), MapRole.Color))))
    val box = SolidMesh.box(name, Pga3dAABB(Pga3dPoint(0, 0, 0), Pga3dPoint(side, side, side)))
    val foot = SolidMesh.box("foot", Pga3dAABB(Pga3dPoint(0, -0.1, 0), Pga3dPoint(0.1, 0, 0.1)))
    Model(Node(name, parts = ArraySeq(MeshPart(box, paint), MeshPart(foot, paint.copy(name = "rubber", baseColorMap = null, slot = null)))))
  }

  private def sideOf(text: String, name: String): Double =
    text.linesIterator.map(_.split(' ')).collectFirst { case Array(`name`, side) => side.toDouble }.getOrElse(throw new IllegalArgumentException(s"no '$name' on the shelf"))
}
