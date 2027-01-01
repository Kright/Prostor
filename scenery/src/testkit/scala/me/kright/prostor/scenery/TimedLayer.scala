package me.kright.prostor.scenery

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.loading.{PartModel, PartThing}
import me.kright.prostor.region.{Region, RegionCell}
import me.kright.prostor.scene.MaterialType

import java.util.concurrent.atomic.LongAdder
import scala.collection.immutable.ArraySeq

/** A layer that counts what its things take of the cores, and the making of its models. */
final class TimedLayer(val layer: SceneryLayer) extends SceneryLayer {
  private val ns = ArraySeq.fill(CellDetail.values.length)(new LongAdder)
  private val cells = ArraySeq.fill(CellDetail.values.length)(new LongAdder)

  override def key: String = layer.key

  override def materials: ArraySeq[MaterialType[?]] = layer.materials

  override def things(plan: RegionCell, detail: CellDetail): ArraySeq[PartThing] = {
    cells(detail.ordinal).increment()
    timed(detail)(layer.things(plan, detail)).map {
      case model: PartModel => new PartModel(model.places)(timed(detail)(model.make))
      case file => file
    }
  }

  override def wide(square: WideSquare): ArraySeq[PartThing] = layer.wide(square)

  override def life(app: ProstorApp, region: Region): SceneryLife | Null = layer.life(app, region)

  def told: String = {
    val times = for (detail <- CellDetail.values if cells(detail.ordinal).sum > 0) yield
      f"$detail ${ns(detail.ordinal).sum * 1e-6 / cells(detail.ordinal).sum}%.1f ms x ${cells(detail.ordinal).sum}"
    s"${layer.getClass.getSimpleName}: ${times.mkString(", ")}"
  }

  private inline def timed[T](detail: CellDetail)(inline body: T): T = {
    val from = System.nanoTime()
    try body finally ns(detail.ordinal).add(System.nanoTime() - from)
  }
}
