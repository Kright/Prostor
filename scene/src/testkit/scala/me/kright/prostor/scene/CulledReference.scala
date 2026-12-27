package me.kright.prostor.scene

import me.kright.gametools.pga3d.geom.Pga3dSphere
import me.kright.prostor.scene.cull.{ChosenVersion, DrawnObject}
import me.kright.prostor.scene.gpu.SceneTables
import me.kright.prostor.vulkan.DrawIndexed
import org.scalatest.Assertions.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** `scene/DESIGN.md`, section 4, once more in Scala and in doubles. What lies so close to a border that floats may put it on the
 * other side is not checked, and is rare. */
final class CulledReference(tables: SceneTables, lods: LodByError, culled: Culled) {
  private val viewpoint = culled.viewpoint
  private val slots = culled.chosen.indices
  private val parts = slots.map(tables.objects.partAt)
  private val versions = mutable.HashMap(0 -> LodVersion.end)

  for (part <- parts if part != null) {
    val mesh = part.nn.mesh
    for ((lod, i) <- mesh.mesh.lods.zipWithIndex) {
      versions.getOrElseUpdate(mesh.firstVersion + i, LodVersion(0, mesh.firstIndex + lod.firstIndex, lod.indexCount, mesh.firstVertex))
    }
  }

  def requireVersions(): Unit = {
    var unsure = 0
    for (slot <- slots) {
      val part = parts(slot)
      val found = culled.chosen(slot)
      if (part == null) assert(found == ChosenVersion(0, 0), s"the hole $slot")
      else {
        val sphere = tables.objects.sphere(slot)
        val distance = Math.max((sphere.center - viewpoint.position).norm - sphere.r, 0)
        val slack = 1e-6 * (distance + 2 * sphere.r + 1)
        val range = distanceOfRange(part, slot, distance)
        val slackOfRange = if (range.radius == 0) slack else 4e-7 * (range.metres + 2 * range.radius + 1)
        val (least, most) = (chosenAt(part, sphere, distance - slack, Math.max(range.metres - slackOfRange, 0)), chosenAt(part, sphere, distance + slack, range.metres + slackOfRange))
        if (least != most) unsure += 1
        else assert(found == least, s"the version of the object $slot at $distance m, ${found.version - part.mesh.firstVersion} and ${found.eighths} eighths")
      }
    }
    assert(unsure <= 1 + slots.size / 500, "versions close to a border")
  }

  def requireSeen(): Unit = {
    var unsure = 0
    for ((group, list) <- viewpoint.groups.zipWithIndex) {
      val volumes = group.cameras.map(_.volume(viewpoint.origin))
      for (slot <- slots) {
        if (parts(slot) == null) assert(!culled.isSeen(list, slot), s"the hole $slot")
        else {
          val sphere = tables.objects.sphere(slot)
          val center = sphere.center - viewpoint.origin
          val radius = sphere.r + parts(slot).nn.material.materialType.reach
          val slack = 1e-6 * (center.norm + radius + 1)
          def mayShow(radius: Double): Boolean = volumes.exists(_.mayIntersectSphere(center.x, center.y, center.z, radius))
          if (mayShow(radius - slack) != mayShow(radius + slack)) unsure += 1
          else assert(culled.isSeen(list, slot) == (mayShow(radius) && !shown(culled.chosen(slot)).isNothing), s"the object $slot in the list $list, $sphere from ${viewpoint.origin}")
        }
      }
    }
    assert(unsure <= 1 + slots.size / 500, "spheres that touch a plane")
  }

  /** of the versions and the bits that were found */
  def requireLists(hasCount: Boolean): Unit = {
    val groups = (slots.size + 63) / 64
    val expected = mutable.HashMap[(list: Int, bucket: Int, isSwitching: Boolean), mutable.ArrayBuffer[DrawIndexed]]()
    for (list <- 0 until culled.listCount; group <- 0 until groups) {
      val neighbours = (group * 64 until Math.min(group * 64 + 64, slots.size)).filter(parts(_) != null)
      val firstOfChain = neighbours.reverse.map(slot => parts(slot).nn.chain -> slot).toMap
      val seen = neighbours.filter(culled.isSeen(list, _)).map(slot => (slot, shown(culled.chosen(slot))))
      val ordered = seen.sortBy { case (slot, chosen) =>
        (firstOfChain(parts(slot).nn.chain), chosen.version, chosen.isBeginning, chosen.isEnding, chosen.eighths > 0, slot)
      }
      val firstPlace = (list * groups + group) * 64
      for (((slot, chosen), i) <- ordered.zipWithIndex) {
        assert(culled.drawn(firstPlace + i) == DrawnObject(slot, chosen.eighths), s"the place $i of the group $group in the list $list")
      }
      var i = 0
      while (i < ordered.size) {
        def commandOf(at: Int): (Int, Int, Int, Boolean) = {
          val (slot, chosen) = ordered(at)
          (parts(slot).nn.chain, chosen.finer, chosen.next, chosen.eighths > 0)
        }

        var end = i
        while (end < ordered.size && commandOf(end) == commandOf(i)) end += 1
        val (_, version, next, isSwitching) = commandOf(i)
        val commands = expected.getOrElseUpdate((list, parts(ordered(i)._1).nn.bucket, isSwitching), mutable.ArrayBuffer())
        commands += drawOf(version, end - i, firstPlace + i)
        if (isSwitching) commands += drawOf(next, end - i, firstPlace + i + (1 << 26))
        i = end
      }
    }

    for (row <- culled.rows) {
      val commands = expected.remove((row.list, row.bucket, row.isSwitching)).getOrElse(Seq.empty)
      assert(row.length == commands.size, s"the length of the list ${row.list}, bucket ${row.bucket}, switching: ${row.isSwitching}")
      assert(row.shown(hasCount) == commands, s"the list ${row.list}, bucket ${row.bucket}, switching: ${row.isSwitching}")
      if (!hasCount) assert(row.commands.drop(row.length).forall(_ == DrawIndexed(0, 0, 0, 0, 0)), "commands that nobody has written")
    }
    assert(expected.isEmpty, "rows that are not there")
  }

  private def drawOf(version: Int, instances: Int, firstInstance: Int): DrawIndexed = {
    val drawn = versions(version)
    DrawIndexed(drawn.indexCount, instances, drawn.firstIndex, drawn.vertexOffset, firstInstance)
  }

  /** the eighths in whole samples */
  private def shown(chosen: ChosenVersion): ChosenVersion = {
    val ofNext = Math.floor(chosen.eighths * culled.samples / 8.0 + 0.5).toInt
    if (ofNext == culled.samples) ChosenVersion(chosen.next, 0)
    else ChosenVersion(if (chosen.isBeginning && ofNext == 0) 0 else chosen.version, ofNext * 8 / culled.samples, chosen.isEnding, chosen.isBeginning)
  }

  /** what `begin`, `end` and the distances of nodes are compared with */
  private def distanceOfRange(part: ScenePart, slot: Int, distance: Double): (metres: Double, radius: Double) = {
    val versions = part.node.versionsAbove
    if (versions == null) (distance, 0.0)
    else {
      val stand = (slot - part.firstSlot) / (part.node.objectCount / part.node.standCount)
      val place = versions.inWorld(stand)
      val ball = versions.versionsBall.nn.sphere
      (Math.max((place(ball.center) - viewpoint.position).norm - place.scale * ball.r, 0), place.scale * ball.r)
    }
  }

  /** @param reach of the switch before: a band does not go over it */
  private def rangesOf(node: SceneNode): ArraySeq[(reach: Double, begin: Double, end: Double, band: Double)] = {
    val from = node.nearestAbove(_.lod != null)
    val versions = node.versionsAbove
    val said = ArraySeq(from, versions).filter(_ != null).map(_.nn).distinctBy(System.identityHashCode).map(_.lod.nn).map(own => (reach = 0.0, begin = own.begin, end = own.end, band = own.band))
    if (versions == null || (versions eq node)) said
    else {
      val own = versions.lod.nn
      val number = versions.children.indexWhere(child => node.isWithin(child))
      val borders = (0.0 +: own.distances.map(_ * own.detail)).padTo(number + 2, Double.PositiveInfinity)
      val isLast = number == versions.children.size - 1
      said.appended((reach = if (number == 0) 0 else borders(number - 1), begin = borders(number), end = if (isLast) Double.PositiveInfinity else borders(number + 1), band = own.band))
    }
  }

  private def chosenAt(part: ScenePart, sphere: Pga3dSphere, distance: Double, ofRange: Double): ChosenVersion = {
    val from = part.node.nearestAbove(_.lod != null)
    val own = if (from == null) NodeLod() else from.lod.nn
    val byRule = if (own.distances.isEmpty || own.childrenAreVersions) byErrors(part, sphere, distance, own.detail) else byDistances(part.mesh.mesh.lods.size, distance, own)
    val single = part.mesh.firstVersion + (byRule + 4) / 8
    val ranges = rangesOf(part.node)
    if (ranges.isEmpty) return ChosenVersion(part.mesh.firstVersion + byRule / 8, byRule % 8)

    val first = ranges.maxBy(_.begin)
    val last = ranges.minBy(_.end)
    if (first.begin >= last.end) ChosenVersion(0, 0, isBeginning = true)
    else if (ofRange >= last.end) ChosenVersion(0, 0)
    else if (ofRange < first.begin) {
      val there = eighthsOver(ofRange, Math.max(first.begin * (1 - first.band), first.reach), first.begin)
      ChosenVersion(if (there == 0) 0 else single, there, isBeginning = true)
    } else {
      val gone = if (last.end.isInfinite) 0 else eighthsOver(ofRange, Math.max(last.end * (1 - last.band), first.begin), last.end)
      if (gone == 0) ChosenVersion(part.mesh.firstVersion + byRule / 8, byRule % 8) else ChosenVersion(single, gone, isEnding = true)
    }
  }

  private def eighthsOver(distance: Double, from: Double, to: Double): Int = if (distance <= from) 0 else ((distance - from) / (to - from) * 8).toInt

  /** as [[byErrors]] */
  private def byDistances(versions: Int, distance: Double, own: NodeLod): Int = {
    val from = own.distances.map(_ * own.detail).take(versions - 1)
    val passed = from.count(_ <= distance)
    if (passed == from.size) passed * 8
    else {
      val begin = Math.max(from(passed) * (1 - own.band), if (passed == 0) 0 else from(passed - 1))
      passed * 8 + (if (distance > begin) ((distance - begin) / (from(passed) - begin) * 8).toInt else 0)
    }
  }

  /** in eighths of versions, from the first one of the mesh */
  private def byErrors(part: ScenePart, sphere: Pga3dSphere, distance: Double, detail: Double): Int = {
    val mesh = part.mesh.mesh
    val errors = mesh.lods.map(_.error / mesh.sphere.r * sphere.r * detail)
    val allowed = Math.max(distance, 0) * viewpoint.pixelAngle * lods.pixels
    val passed = errors.lastIndexWhere(error => error == 0 || allowed >= error * (1 + lods.band))
    val next = passed + 1
    if (next == errors.size || allowed < errors(next)) passed * 8
    else passed * 8 + ((allowed - errors(next)) / (errors(next) * lods.band) * 8).toInt
  }
}
