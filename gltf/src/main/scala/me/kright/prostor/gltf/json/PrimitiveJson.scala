package me.kright.prostor.gltf.json

import scala.collection.immutable.ArraySeq

final case class PrimitiveJson(attributes: Map[String, Int] = Map.empty,
                               indices: Option[Int] = None,
                               material: Option[Int] = None,
                               mode: Int = 4,
                               targets: ArraySeq[JsonObject] = ArraySeq.empty)
