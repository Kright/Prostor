package me.kright.prostor.smoke

import me.kright.gametools.flatarray.FlatView.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

trait SmokeMotionTests extends AnyFunSuite {
  /** a kind that stays */
  protected val lasting: SmokeKind = SmokeKind.tyre.copy(life = 1e6)

  /** as they are now, not at the last step */
  private[smoke] def puffsOf(source: SmokeSource, motion: SmokeMotion): ArraySeq[Puff] = {
    ArraySeq.tabulate(source.puffs.size)(i => source.puffs.all(i).after(motion.time - source.steppedAt))
  }

  private[smoke] def puffsOf(motion: SmokeMotion): ArraySeq[Puff] = motion.sources.to(ArraySeq).flatMap(puffsOf(_, motion))

  private[smoke] def amountOf(motion: SmokeMotion): Double = puffsOf(motion).map(_.amount).sum
}
