package me.kright.prostor.bench

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*
import scala.util.Using

/** Draws scenes, each in an app of its own, so that none depends on another, and keeps what they have drawn. */
final class PicturesCommand(options: BenchOptions, device: BenchDevice) {
  private val tree = options("--tree")
  private val store = new PictureStore(Path.of(options("--store")), device.name)
  private val scenes = BenchScenes.named(options.scenes)(_.isUsual).filter(_.displays == 1 || !options.has("--one-display"))
  private val folder = options.folder

  /** what this tree has not kept yet, for another one to compare with
   *
   * @return whether all could be drawn */
  def keep(): Boolean = {
    store.keepScenes(tree, BenchScenes.all.map(_.name))
    drawEach(scenes.filter(scene => store.of(tree, scene.name) == null)) { (scene, models) =>
      val drawn = draw(scene, models)
      store.keep(tree, scene.name, drawn.picture, drawn.facts)
      SceneVerdict(scene.name, SceneVerdictKind.Kept, "")
    }.forall(_.kind == SceneVerdictKind.Kept)
  }

  /** whether the other tree has drawn all of the scenes that it has */
  def isDrawnBy(another: String): Boolean = {
    val known = store.scenesOf(another)
    known != null && scenes.forall(scene => !known.contains(scene.name) || store.of(another, scene.name) != null)
  }

  /** @return whether all is as it was */
  def compare(against: String): Boolean = {
    println(s"${device.name}, ${scenes.size} scenes")
    clear()
    val known = store.scenesOf(against)
    val verdicts = drawEach(scenes) { (scene, models) =>
      val drawn = draw(scene, models)
      if (options.has("--png")) PictureSheet.write(drawn.picture.shown, folder.resolve(s"$scene.png"))
      val verdict = judge(scene, models, drawn, store.of(against, scene.name), isKnown = known != null && known.contains(scene.name))
      if (tree != against) store.keep(tree, scene.name, drawn.picture, drawn.facts)
      verdict
    }
    if (tree != against) store.keepScenes(tree, BenchScenes.all.map(_.name))
    store.shrinkTo(PicturesCommand.mostBytes)
    report(verdicts)
  }

  /** @return whether there is nothing to be told */
  private def report(verdicts: ArraySeq[SceneVerdict]): Boolean = {
    val told = verdicts.filter(_.kind != SceneVerdictKind.Same)
    println()
    if (told.isEmpty) println(SceneVerdict.summary(verdicts))
    else {
      val lines = SceneVerdict.told(told) :+ SceneVerdict.summary(verdicts)
      Files.createDirectories(folder)
      Files.write(folder.resolve(PicturesCommand.told), lines.asJava)
      lines.foreach(println)
      println(s"sheets are in ${folder.toAbsolutePath}")
    }
    told.isEmpty
  }

  /** In place of another tree: that no bit changes when pieces are left out, and what it changes that meshes are cut, for their triangles go in another order.
   *
   * @return whether nothing is changed by either */
  def compareMeshlets(): Boolean = {
    val cut = BenchScenes.withMeshlets(options.scenes).filter(_.displays == 1 || !options.has("--one-display"))
    println(s"${device.name}, ${cut.size} scenes with meshlets against the same without")
    clear()
    val verdicts = drawEach(cut) { (scene, models) =>
      val plain = BenchScenes.withoutMeshlets(scene)
      val (uncut, whole, pieces) = (draw(plain, models), draw(plain.withMeshlets(areCulled = false), models), draw(scene, models))
      println(s"         ${uncut.facts.triangles} triangles as it is, ${whole.facts.triangles} of cut meshes drawn whole, ${pieces.facts.triangles} of their pieces")
      if (options.has("--png")) PictureSheet.write(pieces.picture.shown, folder.resolve(s"$scene.png"))
      if (pieces.picture.hash != whole.picture.hash) {
        SceneVerdict(scene.name, SceneVerdictKind.Failed, s"to leave pieces out changes the picture\n    ${tell(scene, whole.picture, pieces.picture, "all pieces, then those that are left")}")
      }
      else if (pieces.facts.triangles == whole.facts.triangles) SceneVerdict(scene.name, SceneVerdictKind.Failed, "nothing is left out: it says nothing of meshlets")
      else if (whole.picture.hash != uncut.picture.hash) {
        SceneVerdict(scene.name, SceneVerdictKind.Changed, s"by the order of triangles in cut meshes, drawn whole too\n    ${tell(scene, uncut.picture, whole.picture, "as it is, then of cut meshes")}")
      }
      else SceneVerdict(scene.name, SceneVerdictKind.Same, "")
    }
    report(verdicts)
  }

  private def judge(scene: BenchScene, models: BenchModels, drawn: Drawn, before: SceneShot | Null, isKnown: Boolean): SceneVerdict = {
    val isSame = before != null && before.picture == drawn.picture.hash && before.facts == drawn.facts
    if (isSame && !options.has("--twice")) return SceneVerdict(scene.name, SceneVerdictKind.Same, "")

    // a scene that differs from itself says nothing of the change
    val again = draw(scene, models)
    if (again.picture.hash != drawn.picture.hash) {
      SceneVerdict(scene.name, SceneVerdictKind.Unsteady, tell(scene, drawn.picture, again.picture, "two runs of this tree"))
    } else if (again.facts != drawn.facts) SceneVerdict(scene.name, SceneVerdictKind.Unsteady, again.facts.changesSince(drawn.facts).mkString("; "))
    else if (isSame) SceneVerdict(scene.name, SceneVerdictKind.Same, "twice")
    else if (before == null && isKnown) SceneVerdict(scene.name, SceneVerdictKind.Failed, "the tree to compare with could not draw it")
    else if (before == null) {
      PictureSheet.write(drawn.picture.shown, folder.resolve(s"$scene.png"))
      SceneVerdict(scene.name, SceneVerdictKind.New, folder.resolve(s"$scene.png").toString)
    } else {
      val changes = drawn.facts.changesSince(before.facts)
      if (before.picture == drawn.picture.hash) SceneVerdict(scene.name, SceneVerdictKind.Counted, changes.mkString("\n    "))
      else SceneVerdict(scene.name, SceneVerdictKind.Changed, (tell(scene, store.picture(before.picture), drawn.picture, scene.shows) +: changes).mkString("\n    "))
    }
  }

  private def tell(scene: BenchScene, before: BenchPicture, after: BenchPicture, title: String): String = {
    val difference = new PictureDifference(before, after)
    val file = folder.resolve(s"$scene.png")
    new PictureSheet(s"$scene: $title", difference).write(file)
    PictureSheet.write(before.shown, folder.resolve(s"$scene-before.png"))
    PictureSheet.write(after.shown, folder.resolve(s"$scene-after.png"))
    s"${difference.text}\n    $file"
  }

  private def draw(scene: BenchScene, models: BenchModels): Drawn = Using.resource(new BenchRun(scene, models, device.card)) { run =>
    run.draw(scene.frames)
    val picture = BenchPicture.of(run.app)
    Drawn(picture, run.facts)
  }

  /** One at a time: the loader of Vulkan does not survive several apps that come and go on threads (vulkan/DESIGN.md). */
  private def drawEach(scenes: ArraySeq[BenchScene])(judge: (BenchScene, BenchModels) => SceneVerdict): ArraySeq[SceneVerdict] = {
    if (scenes.isEmpty) return ArraySeq.empty
    BenchModels.requireFiles()
    val begun = System.nanoTime()
    Using.resource(new BenchModels) { models =>
      // the street is long to prepare: its scenes are the last, and it is begun beside the others
      val (ofStreet, others) = scenes.partition(StreetScenes.all.contains)
      val street = Thread.ofPlatform().start { () =>
        if (ofStreet.exists(!_.hasMeshlets)) models.street
        if (ofStreet.exists(_.hasMeshlets)) models.cut.street
      }
      try (others ++ ofStreet).map { scene =>
        val verdict = try judge(scene, models) catch {
          case e: Exception => SceneVerdict(scene.name, SceneVerdictKind.Failed, e.toString)
        }
        println(f"${(System.nanoTime() - begun) / 1e9}%5.1f s  ${scene.name}%-20s ${verdict.kind.said}")
        verdict
      } finally street.join()
    }
  }

  /** what an earlier run has told */
  private def clear(): Unit = if (Files.isDirectory(folder)) {
    Using.resource(Files.list(folder))(_.iterator.asScala.filter(file => file.toString.endsWith(".png") || file.endsWith(PicturesCommand.told)).toArray)
      .foreach(Files.delete(_))
  }
}


private final case class Drawn(picture: BenchPicture, facts: FrameFacts)


private object PicturesCommand {
  private inline val told = "pictures.txt"
  /** some ten trees whose pictures all differ */
  private inline val mostBytes = 6_000_000_000L
}
