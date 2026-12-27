package game

import me.kright.prostor.editor.Editor
import me.kright.prostor.importer.{ModelReader, TestBoxes}
import me.kright.prostor.model.MaterialSlot
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** An editor of somebody else's, by what is public alone: `ReadmeSuite` runs it. */
@main def editBoxes(options: String*): Unit =
  Editor.run(options, readers = ArraySeq(boxes), types = ArraySeq(wetRoad))

final case class Wet(level: Float) derives GpuStruct

/** green where a box is red without it */
val wetRoad: MaterialType[Wet] = MaterialType("wet_road", """
  Surface surface(SurfacePoint at, MaterialRow row, Wet own) {
    Surface s = standardSurface(at, row);
    s.color = vec3(0.02, own.level, 0.02);
    return s;
  }""") { (slot, _) => Wet(slot.numbers("wetness").toFloat) }

val boxes: ModelReader = {
  val format = new TestBoxes().reader
  new ModelReader(format.version, format.endings*)((file, files) => format.read(file, files).withMaterials(_.copy(slot = MaterialSlot("wet_road", Map("wetness" -> 0.6), Map.empty))))
}
