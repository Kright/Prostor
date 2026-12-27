package me.kright.prostor.sky

/** What only absorbs, in a layer high above the ground.
 *
 * @param absorption per metre at the height `middle`, falling evenly to nothing `halfWidth` above it and below */
final case class OzoneLayer(absorption: PerChannel, middle: Double, halfWidth: Double) derives CanEqual {
  require(halfWidth > 0, s"a layer has a width: $this")
}
