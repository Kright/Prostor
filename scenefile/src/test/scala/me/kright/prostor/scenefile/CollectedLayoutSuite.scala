package me.kright.prostor.scenefile

import me.kright.prostor.model.Placement
import org.scalatest.funsuite.AnyFunSuite

import java.io.IOException
import java.nio.channels.ClosedByInterruptException
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.jdk.StreamConverters.*
import scala.util.Using

/** Here a model is a text whose lines name the files that it needs. */
class CollectedLayoutSuite extends AnyFunSuite {
  private def newFolder(): Path = Files.createTempDirectory(Files.createDirectories(Path.of("target", "collected")), "yard").toAbsolutePath.normalize

  private def write(file: Path, text: String): Path = {
    Files.createDirectories(file.getParent)
    Files.writeString(file, text)
  }

  private def filesOf(file: Path): ArraySeq[Path] = file +: ArraySeq.from(Files.readAllLines(file).toArray(Array.empty[String])).filter(_.nonEmpty).map(file.resolveSibling(_).normalize)

  /** each file below by its way, with its text */
  private def all(folder: Path): Map[String, String] = Using.resource(Files.walk(folder))(_.toScala(Seq)).filter(Files.isRegularFile(_))
    .map(file => folder.relativize(file).toString.replace('\\', '/') -> new String(Files.readAllBytes(file), UTF_8)).toMap

  private def folders(folder: Path): Set[String] = Using.resource(Files.walk(folder))(_.toScala(Seq)).filter(Files.isDirectory(_)).map(folder.relativize(_).toString.replace('\\', '/')).toSet - ""

  private def waysOf(layout: Layout): Map[String, String] = layout.models.valuesIterator.map(model => model.name -> model.file).toMap

  /** a scene in `game/yards`, of models beside it, in two folders of one name, and in one that is within another */
  private def yard(): (folder: Path, layout: Layout) = {
    val folder = newFolder()
    write(folder.resolve("game/yards/props/post.glb"), "")
    write(folder.resolve("game/yards/props/house.gltf"), "house.bin\ntextures/wood + 1.png")
    write(folder.resolve("game/yards/props/barn.gltf"), "textures/wood + 1.png")
    write(folder.resolve("game/yards/props/house.bin"), "bin")
    write(folder.resolve("game/yards/props/textures/wood + 1.png"), "wood")
    write(folder.resolve("game/yards/props/other.glb"), "of nobody")
    write(folder.resolve("one/kenney/car.glb"), "")
    write(folder.resolve("one/kenney/big/bus.gltf"), "bus.bin")
    write(folder.resolve("one/kenney/big/bus.bin"), "of the bus")
    write(folder.resolve("two/Kenney/car.glb"), "two.png")
    write(folder.resolve("two/Kenney/two.png"), "another car")
    val lines = Seq("""{"layout":1}""", """{"model":"barn","file":"props/barn.gltf"}""", """{"model":"blue car", "file": "../../one/kenney/car.glb","materials":{"paint":{"color":[0,0,1]}}}""",
      """{"model":"bus","file":"../../one/kenney/big/bus.gltf"}""", """{"model":"car","file":"../../one/kenney/car.glb"}""", """{"model":"car 2","file":"../../two/Kenney/car.glb"}""",
      """{"model":"house",  "file":"props/house.gltf"}""", """{"model":"post","file":"props/post.glb"}""", """{"thing":"car-1","model":"car","at":[ 1,0,0]}""")
    (folder = folder, layout = Layout.read(write(folder.resolve("game/yards/yard.jsonl"), lines.mkString("", "\n", "\n"))))
  }

  test("what lies by the scene keeps its way and its line, what does not goes into `models` by the name of its folder; each file is there once, and the scene is whole when all of the old one is gone") {
    val (folder, layout) = yard()
    val scene = folder.resolve("given/yard/yard.jsonl")
    val collected = CollectedLayout.of(layout)(filesOf)
    val told = ArrayBuffer[Long]()
    assert(collected.taken(scene).isEmpty)
    collected.write(scene, told += _)
    val there = all(scene.getParent)
    val ways = collected.files.map(_.way)
    assert(ways.toSet == Set("props/barn.gltf", "props/house.gltf", "props/house.bin", "props/textures/wood + 1.png", "props/post.glb", "models/kenney/car.glb", "models/kenney/big/bus.gltf",
      "models/kenney/big/bus.bin", "models/Kenney-2/car.glb", "models/Kenney-2/two.png"))
    assert(ways.distinct == ways && there.keySet == ways.toSet + "yard.jsonl")
    assert(told.toSeq == told.sorted.toSeq && told.last == collected.bytes && collected.bytes == there.removed("yard.jsonl").values.map(_.length).sum)

    for (name <- Seq("game", "one", "two")) Files.move(folder.resolve(name), folder.resolve(s"$name of before"))
    val moved = Layout.read(scene)
    assert(waysOf(moved) == Map("barn" -> "props/barn.gltf", "blue car" -> "models/kenney/car.glb", "bus" -> "models/kenney/big/bus.gltf", "car" -> "models/kenney/car.glb",
      "car 2" -> "models/Kenney-2/car.glb", "house" -> "props/house.gltf", "post" -> "props/post.glb"))
    for (line <- Seq("""{"model":"house",  "file":"props/house.gltf"}""", """{"thing":"car-1","model":"car","at":[ 1,0,0]}""")) assert(there("yard.jsonl").contains(line + "\n"))
    assert(there("models/Kenney-2/two.png") == "another car" && moved.model("blue car").materials.contains("paint"))

    val again = CollectedLayout.of(moved)(filesOf)
    again.write(folder.resolve("again/yard.jsonl"))
    assert(all(folder.resolve("again")) == there, "what is in order comes out as it was")
  }

  test("a folder of models around that of the scene, one with the name of a collected one, and a scene of shapes alone") {
    val folder = newFolder()
    write(folder.resolve("game/car.gltf"), "yards/paint.png")
    write(folder.resolve("game/yards/paint.png"), "paint")
    write(folder.resolve("game/yards/models/game/post.glb"), "")
    val layout = Layout.empty(folder.resolve("game/yards")).withModel(LayoutModel("car", "../car.gltf")).withModel(LayoutModel("post", "x/../models/game/post.glb"))
    CollectedLayout.of(layout)(filesOf).write(folder.resolve("out/a.jsonl"))
    val there = all(folder.resolve("out"))
    assert(there.keySet == Set("a.jsonl", "models/game-2/car.gltf", "models/game-2/yards/paint.png", "models/game/post.glb"))
    assert(waysOf(Layout.read(folder.resolve("out/a.jsonl"))) == Map("car" -> "models/game-2/car.gltf", "post" -> "models/game/post.glb"))

    val shapes = Layout.empty(folder).withThing(LayoutThing("start", null: String | Null, Placement.id))
    CollectedLayout.of(shapes)(filesOf).write(folder.resolve("shapes/b.jsonl"))
    assert(all(folder.resolve("shapes")) == Map("b.jsonl" -> shapes.text))
  }

  test("a file that is not there is told with the model that needs it, before anything is copied; what the reader of models refuses comes through") {
    val (folder, layout) = yard()
    val bus = folder.resolve("one/kenney/big/bus.bin")
    Files.delete(bus)
    assert(intercept[IOException](CollectedLayout.of(layout)(filesOf)).getMessage == s"there is no file $bus, which the model 'bus' needs")
    val post = folder.resolve("game/yards/props/post.glb")
    Files.delete(post)
    assert(intercept[IOException](CollectedLayout.of(layout.withoutModel("bus"))(filesOf)).getMessage == s"there is no file $post, which the model 'post' needs")
    assert(intercept[IllegalStateException](CollectedLayout.of(layout)(_ => throw new IllegalStateException("no"))).getMessage == "no")
  }

  test("an error, an interrupt and a stop in the midst leave nothing of it and all that was there; files that are written over are told before") {
    val (folder, layout) = yard()
    val target = folder.resolve("given")
    write(target.resolve("yard.jsonl"), "an older scene")
    write(target.resolve("props/post.glb"), "an older post")
    write(target.resolve("notes.txt"), "of somebody")
    val (before, foldersBefore) = (all(target), folders(target))
    val scene = target.resolve("yard.jsonl")
    val collected = CollectedLayout.of(layout)(filesOf)
    assert(collected.taken(scene).toSet == Set("props/post.glb", "yard.jsonl"))

    def isAsBefore: Boolean = all(target) == before && folders(target) == foldersBefore

    def after(bytes: Long)(what: => Unit): Long => Unit = done => if (done >= bytes) what

    intercept[IllegalStateException](collected.write(scene, after(10)(throw new IllegalStateException("enough"))))
    assert(isAsBefore)
    intercept[ClosedByInterruptException](collected.write(scene, after(10)(Thread.currentThread.interrupt())))
    assert(Thread.interrupted() && isAsBefore)
    val last = collected.files.last.from
    val text = Files.readString(last)
    val why = intercept[IOException](collected.write(scene, after(1)(Files.deleteIfExists(last)))).getMessage.nn
    assert(why.startsWith(s"$last cannot be read: ") && isAsBefore)
    write(last, text)
    intercept[IllegalStateException](collected.write(folder.resolve("new/deep/yard.jsonl"), after(10)(throw new IllegalStateException("enough"))))
    assert(!Files.exists(folder.resolve("new")))

    collected.write(scene)
    assert(all(target).keySet == before.keySet ++ collected.files.map(_.way) && all(target)("notes.txt") == "of somebody" && all(target)("props/post.glb") == "")
  }

  test("a move that fails at the end leaves none of the files that are new, and says which it was") {
    val (folder, layout) = yard()
    val target = folder.resolve("given")
    write(target.resolve("models/kenney"), "a file with the name of a folder")
    val why = intercept[IOException](CollectedLayout.of(layout)(filesOf).write(target.resolve("yard.jsonl"))).getMessage.nn
    assert(why.contains(target.resolve("models/kenney").toString) && all(target).keySet == Set("models/kenney") && folders(target) == Set("models"))
  }

  test("it is refused to go over what the scene is made of, by a link too, and where a folder is in the place of a file") {
    val (folder, layout) = yard()
    val collected = CollectedLayout.of(layout)(filesOf)
    val before = all(folder)
    Files.createSymbolicLink(folder.resolve("link"), folder.resolve("game/yards"))
    for (place <- Seq("game/yards", "link")) {
      val scene = folder.resolve(place).resolve("other.jsonl")
      assert(intercept[IOException](collected.write(scene)).getMessage.nn.contains("is one of the files that the scene is made of"))
    }
    Files.createDirectories(folder.resolve("given/props/post.glb"))
    assert(intercept[IOException](collected.taken(folder.resolve("given/yard.jsonl"))).getMessage.nn.contains("post.glb is a folder"))
    assert(all(folder) == before)
  }
}
