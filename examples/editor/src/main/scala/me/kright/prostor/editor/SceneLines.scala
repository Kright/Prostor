package me.kright.prostor.editor

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.scenefile.{Layout, LayoutModel, LayoutThing}
import me.kright.prostor.scene.CountText

import scala.collection.immutable.ArraySeq

/** The scene for an agent: lines of its file, as many as can be read, and what is not in them. */
private[editor] final class SceneLines(val desk: SceneDesk, val told: ToldLines) {
  private def layout: Layout = desk.scene.layout

  /** @param isWanted of the things; null for all, and then what else there is to choose from is told too
   * @param hasReach where each of them reaches too */
  def text(isWanted: (LayoutThing => Boolean) | Null, hasReach: Boolean = false): String = {
    val found = ArraySeq.from(layout.things.valuesIterator.filter(thing => isWanted == null || isWanted(thing)))
    val things = found.take(SceneLines.mostThings)
    val models = ArraySeq.from(layout.models.valuesIterator.filter(model => isWanted == null || things.exists(thing => model.name.equals(thing.model)))).take(SceneLines.mostModels)
    val sky = layout.sky
    val head = ArraySeq(
      s"${desk.scene.name}: ${CountText.of(layout.things.size, "thing")}, ${if (desk.hasChanges) "changed since it was saved" else "saved"}.$steps",
      if (desk.chosen.isEmpty) "The owner has chosen nothing." else s"The owner has chosen ${SceneLines.named(desk.chosen.names)}: `select` tells more.",
      if (things.size < found.size) s"**Of ${found.size} things the first ${things.size} by name are below**: ask by `name`, `group` or `around`."
      else if (isWanted == null) "All its lines:"
      else s"${CountText.of(found.size, "thing")} found.")
    val lines = (if (sky == null || isWanted != null) ArraySeq.empty[String] else ArraySeq(told.tell(sky))) ++ models.map(told.tell) ++ things.map(thing => if (hasReach) s"${told.tell(thing)}\n${reachOf(thing.name)}" else told.tell(thing))
    val rest = models.map(sizeOf) ++ (if (isWanted == null) groups ++ files else ArraySeq.empty[String])
    (head ++ lines ++ rest).mkString("\n")
  }

  /** as it stands: copies that hang at the mouse are in no step yet */
  def chosen: String = {
    val names = desk.chosen.names
    if (names.isEmpty) "Nothing is chosen."
    else {
      val lines = names.takeRight(SceneLines.mostChosen).map { name =>
        val state = s"${if (desk.states.isLocked(name)) ", locked" else ""}${if (desk.states.isHidden(name)) ", hidden from the eye of the owner" else ""}"
        s"${told.tell(desk.scene.standing.layout.thing(name))}\n${reachOf(name)}$state"
      }
      s"Chosen: ${CountText.of(names.size, "thing")}, the last one is what the owner means by \"this one\"${if (lines.size < names.size) s", the last ${lines.size} are" else ""}:\n${lines.mkString("\n")}"
    }
  }

  private def reachOf(name: String): String = {
    val lamp = desk.scene.standing.lamp(name)
    if (lamp == null) s"  it reaches ${SceneLines.of(desk.sight.boxOf(name))}"
    else s"  its light gives ${CountText.number(lamp.lamp.luxAt(LampMarks.edge))} lx ${LampMarks.edge.toInt} m away and ends ${CountText.metres(lamp.lamp.reach)} from it"
  }

  private def steps: String = {
    val (last, undone) = (desk.scene.lastStep, desk.scene.undoneStep)
    s"${if (last == null) "" else s" The last step: \"$last\"."}${if (undone == null) "" else s" Undone and may be done again: \"$undone\"."}"
  }

  private def groups: ArraySeq[String] = {
    val counts = layout.things.valuesIterator.flatMap(thing => Option(thing.group)).toSeq.groupMapReduce(identity)(_ => 1)(_ + _).toSeq.sorted
    if (counts.isEmpty) ArraySeq.empty else ArraySeq(s"Groups: ${SceneLines.named(counts.map((name, count) => s"$name ($count)"))}")
  }

  private def files: ArraySeq[String] = {
    val offered = desk.shelf.files.flatMap(file => Option(FileNames.modelOf(layout, file)).map(_.file))
    if (offered.isEmpty) ArraySeq.empty else ArraySeq(s"""Files that a line {"model":…,"file":…} may have: ${SceneLines.named(offered)}""")
  }

  private def sizeOf(model: LayoutModel): String = {
    val (shown, why) = (desk.scene.standing.model(model.name), desk.scene.standing.failure(model.name))
    if (why != null) s"The model '${model.name}' cannot be read: ${why.getMessage}"
    else if (shown == null) s"The model '${model.name}' is not read yet"
    else s"The model '${model.name}' reaches ${SceneLines.of(shown.model.box)} about its place"
  }
}


private[editor] object SceneLines {
  private inline val mostThings = 200
  private inline val mostModels = 100
  private inline val mostChosen = 30
  private inline val mostNames = 40

  /** the first of them */
  def named(names: Iterable[String]): String =
    s"${names.take(mostNames).mkString(", ")}${if (names.size > mostNames) s" and ${names.size - mostNames} more" else ""}"

  /** metres from a point to a box, 0 within it */
  def distance(point: Pga3dPoint, box: Pga3dAABB): Double = {
    def beyond(x: Double, least: Double, most: Double): Double = Math.max(0, Math.max(least - x, x - most))

    Math.hypot(Math.hypot(beyond(point.x, box.min.x, box.max.x), beyond(point.y, box.min.y, box.max.y)), beyond(point.z, box.min.z, box.max.z))
  }

  private def of(box: Pga3dAABB): String = s"from ${of(box.min)} to ${of(box.max)}"

  /** to a millimetre */
  private def of(point: Pga3dPoint): String =
    ArraySeq(point.x, point.y, point.z).map(BigDecimal(_).setScale(3, BigDecimal.RoundingMode.HALF_UP).bigDecimal.stripTrailingZeros.toPlainString).mkString("[", ", ", "]")
}
