package me.kright.prostor.scene.cull

import me.kright.prostor.glsl.{GlslPiece, PackedBits}
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** What a [[LodRule]] and a [[NodeLod]] have chosen for an object: a version and the eighths of its samples that belong to the next one already, or to nothing, if it [[isEnding]]; if it
 * [[isBeginning]], they are those that the version itself has already, and the others are of nothing.
 * The version 0 is that of a thing that has ended or has not begun: nothing. */
final case class ChosenVersion(bits: Int) derives GpuStruct, CanEqual {
  /** the number of a [[LodVersion]] among all */
  def version: Int = ChosenVersion.version.of(bits)

  def eighths: Int = ChosenVersion.eighths.of(bits)

  /** no version comes after this one: by the end of a [[NodeLod]] */
  def isEnding: Boolean = ChosenVersion.ending.of(bits) != 0

  /** nothing came before it: by the begin of a [[NodeLod]] */
  def isBeginning: Boolean = ChosenVersion.beginning.of(bits) != 0

  def isNothing: Boolean = version == 0

  /** what has the samples that are not among the [[eighths]] */
  def finer: Int = if (isBeginning) 0 else version

  /** what the [[eighths]] belong to */
  def next: Int = if (isEnding) 0 else if (isBeginning) version else version + 1

  /** two versions of a mesh at once */
  def isBetweenVersions: Boolean = eighths > 0 && !isEnding && !isBeginning

  /** as the function of GLSL */
  def shownWith(samples: Int): ChosenVersion = {
    val ofNext = (eighths * samples + 4) / 8
    if (ofNext == samples) ChosenVersion(next, eighths = 0)
    else ChosenVersion(if (ofNext == 0) finer else version, ofNext * 8 / samples, isEnding, isBeginning)
  }
}


object ChosenVersion {
  val version: PackedBits = PackedBits("the version of an object", shift = 0, count = 20)
  val eighths: PackedBits = PackedBits("the eighths of a switch", shift = 20, count = 3)

  private val ending: PackedBits = PackedBits("whether nothing comes next", shift = 23, count = 1)
  private val beginning: PackedBits = PackedBits("whether nothing came before", shift = 24, count = 1)

  def apply(version: Int, eighths: Int, isEnding: Boolean = false, isBeginning: Boolean = false): ChosenVersion =
    ChosenVersion(this.version(version) | this.eighths(eighths) | ending(if (isEnding) 1 else 0) | beginning(if (isBeginning) 1 else 0))

  val glsl: GlslPiece = new GlslPiece("chosen_version", ArraySeq(GpuStruct[ChosenVersion]),
    s"""// gives: ChosenVersion chosenVersion(int version, int eighths); ChosenVersion shownWith(ChosenVersion chosen, int samples)
       |// gives: int eighthsOf(ChosenVersion chosen); int versionOf(ChosenVersion chosen); bool isEnding(ChosenVersion chosen); int nextOf(ChosenVersion chosen)
       |// gives: ChosenVersion endingVersion(int version, int eighths); ChosenVersion beginningVersion(int version, int eighths); bool isBeginning(ChosenVersion chosen)
       |// gives: int finerOf(ChosenVersion chosen); bool isBetweenVersions(ChosenVersion chosen)
       |ChosenVersion chosenVersion(int version, int eighths) { return ChosenVersion(version | eighths << ${eighths.shift}); }
       |int versionOf(ChosenVersion chosen) { return ${version.glsl("chosen.bits")}; }
       |int eighthsOf(ChosenVersion chosen) { return ${eighths.glsl("chosen.bits")}; }
       |bool isEnding(ChosenVersion chosen) { return ${ending.glsl("chosen.bits")} != 0; }
       |// the eighths belong to nothing
       |ChosenVersion endingVersion(int version, int eighths) { return ChosenVersion(version | eighths << ${eighths.shift} | 1 << ${ending.shift}); }
       |bool isBeginning(ChosenVersion chosen) { return ${beginning.glsl("chosen.bits")} != 0; }
       |// the eighths are what is there of it
       |ChosenVersion beginningVersion(int version, int eighths) { return ChosenVersion(version | eighths << ${eighths.shift} | 1 << ${beginning.shift}); }
       |bool isBetweenVersions(ChosenVersion chosen) { return eighthsOf(chosen) > 0 && !isEnding(chosen) && !isBeginning(chosen); }
       |// what has the other samples: 0 is nothing
       |int finerOf(ChosenVersion chosen) { return isBeginning(chosen) ? 0 : versionOf(chosen); }
       |// what the eighths belong to: 0 is nothing
       |int nextOf(ChosenVersion chosen) { return isEnding(chosen) ? 0 : isBeginning(chosen) ? versionOf(chosen) : versionOf(chosen) + 1; }
       |
       |// with so many samples a pixel, 1 to 8: the eighths become whole samples, and with one sample the larger share takes it
       |ChosenVersion shownWith(ChosenVersion chosen, int samples) {
       |  int ofNext = (eighthsOf(chosen) * samples + 4) / 8;
       |  if (ofNext == samples) return chosenVersion(nextOf(chosen), 0);
       |  int eighths = ofNext * 8 / samples;
       |  if (isBeginning(chosen)) return beginningVersion(ofNext == 0 ? 0 : versionOf(chosen), eighths);
       |  return isEnding(chosen) ? endingVersion(versionOf(chosen), eighths) : chosenVersion(versionOf(chosen), eighths);
       |}
       |""".stripMargin)
}
