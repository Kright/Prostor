package me.kright.prostor.scenery.green

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.importer.ModelSource
import me.kright.prostor.model.Placement

import scala.collection.immutable.ArraySeq

/** Things of several models that go about, told by one number each: a [[Herd]] for each model.
 *
 * @param sources   by number
 * @param shadowsTo and the others as of a [[Herd]] */
final class Herds(app: ProstorApp, sources: ArraySeq[ModelSource], shadowsTo: Double, oftenTo: Double, seenTo: Double = Double.PositiveInfinity) extends AutoCloseable {
  private val unlike = sources.distinct
  /** by number: which herd, and which one of it */
  private val herdOf: Array[Int] = sources.map(unlike.indexOf(_)).toArray
  private val stands: Array[Int] = {
    val next = new Array[Int](unlike.length)
    herdOf.map { herd =>
      next(herd) += 1
      next(herd) - 1
    }
  }
  val all: Array[Herd] = Array.tabulate(unlike.length)(herd => new Herd(app, unlike(herd), herdOf.count(_ == herd), shadowsTo, oftenTo, seenTo))

  /** once a frame, before the others are told */
  def begin(): Unit = {
    var herd = 0
    while (herd < all.length) {
      all(herd).begin()
      herd += 1
    }
  }

  /** whether [[put]] has to be called in this frame */
  def isDue(i: Int, eye: Pga3dPoint, x: Double, y: Double, z: Double): Boolean = all(herdOf(i)).isDue(stands(i), eye, x, y, z)

  def put(i: Int, eye: Pga3dPoint, place: Placement): Unit = all(herdOf(i)).put(stands(i), eye, place)

  def hide(i: Int): Unit = all(herdOf(i)).hide(stands(i))

  override def close(): Unit = all.foreach(_.close())
}
