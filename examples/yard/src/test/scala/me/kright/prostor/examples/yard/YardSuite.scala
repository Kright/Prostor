package me.kright.prostor.examples.yard

import me.kright.prostor.engine.*
import me.kright.prostor.view.SeenPixel
import me.kright.prostor.scenefile.Layout
import me.kright.prostor.model.SolidShape

import java.nio.file.attribute.FileTime
import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.util.Using

class YardSuite extends ExampleTests {
  cardTest("yard: a line that is changed is seen without a new start, and a file with a mistake leaves the yard as it was") { card =>
    val file = Files.createTempFile("prostor-yard", ".jsonl")
    def write(changedAt: Long, ball: String): Unit = {
      Files.writeString(file, s"""{"layout":1}\n{"thing":"start","at":[0,0.5,-4]}\n$ball\n""")
      Files.setLastModifiedTime(file, FileTime.fromMillis(changedAt))
    }
    def seenAfter(frames: Int): SeenPixel = {
      write(1000, """{"thing":"ball","box":[1,1,1],"material":{"color":[0.6,0.01,0.01]},"at":[0,0,0]}""")
      val script: (Long, FrameInput) => Unit = (frame, _) => frame match {
        case 2 => write(2000, """{"thing":"ball","box":[1,1,1],"material":{"color":[0.6,0.01,0.01]},"at":[0,0,2]}""")
        case 4 => write(3000, """{"thing":"ball","box":[1,1,1],"material":{"color":[0.6,0.01,0.01]},"at":[0,0,4],"colour":"blue"}""")
        case _ => ()
      }
      Using.resource(exampleApp(card, new HeadlessRun(frames, script = script))) { app =>
        playYard(app, file)
        app.pixel(240, 135)
      }
    }
    try for ((frames, distance) <- ArraySeq(1 -> 3.5, 4 -> 5.5, 8 -> 5.5)) {
      val seen = seenAfter(frames)
      assert(isRed(seen.radiance) && Math.abs(seen.distance - distance) < 0.01)
    } finally Files.delete(file)
  }

  cardTest("yard: a file that cannot be opened for a while leaves the yard as it was, and what comes after it is seen") { card =>
    val file = Files.createTempFile("prostor-yard", ".jsonl")
    def write(changedAt: Long, z: Int): Unit = {
      Files.deleteIfExists(file)
      Files.writeString(file, s"""{"layout":1}\n{"thing":"start","at":[0,0.5,-4]}\n{"thing":"ball","box":[1,1,1],"material":{"color":[0.6,0.01,0.01]},"at":[0,0,$z]}\n""")
      Files.setLastModifiedTime(file, FileTime.fromMillis(changedAt))
    }
    write(1000, z = 0)
    val script: (Long, FrameInput) => Unit = (frame, _) => frame match {
      case 2 =>
        // a folder cannot be read as a file, on any system
        Files.delete(file)
        Files.createDirectory(file)
      case 5 => write(3000, z = 2)
      case _ => ()
    }
    try Using.resource(exampleApp(card, new HeadlessRun(8, script = script))) { app =>
      playYard(app, file)
      assert(Math.abs(app.pixel(240, 135).distance - 5.5) < 0.01)
    } finally Files.delete(file)
  }

  test("a street of shapes and a car is written as a save would write it") {
    val file = Path.of("blockout.jsonl")
    if (!Files.exists(file)) cancel("no sources here")
    val street = Layout.read(file)
    assert(street.text == Files.readString(file))
    assert(street.things.valuesIterator.flatMap(thing => Option(thing.shape)).map(_.kind).toSet == SolidShape.values.toSet)
  }

  test("the yard of the examples is written as a save would write it, and its models come by tools/models") {
    val file = Path.of("yard.jsonl")
    if (!Files.exists(file)) cancel("no sources here")
    assert(Layout.read(file).text == Files.readString(file))
    val known = Files.readString(Path.of("../../tools/models.txt"))
    for (model <- Layout.read(file).models.values) assert(known.contains(model.file.stripPrefix("../../.tools/models/")))
  }
}
