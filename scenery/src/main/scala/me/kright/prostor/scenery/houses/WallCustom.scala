package me.kright.prostor.scenery.houses

import me.kright.prostor.model.LinearColor
import me.kright.prostor.region.{GeoBox, GeoPoint}

import scala.collection.immutable.ArraySeq

/** Of what a land builds the walls of its houses and how it paints them, where the map does not tell.
 *
 * @param plasters  the colours of plaster, the frequent ones more than once
 * @param ofBrick   the share of cottages and of small blocks that show their bricks
 * @param ofWood    that of cottages of boards
 * @param ofBeams   that of small houses of an old town with beams in their walls
 * @param boards    the colours of wood
 * @param tiles     the colours of clay on roofs
 * @param hasPlates blocks of flats are of large plates of concrete */
final case class WallCustom(plasters: ArraySeq[LinearColor], ofBrick: Double = 0.08, bricks: ArraySeq[LinearColor] = WallCustom.redBricks, ofWood: Double = 0, boards: ArraySeq[LinearColor] = WallCustom.paintedBoards,
                            ofBeams: Double = 0, tiles: ArraySeq[LinearColor] = WallCustom.brownTiles, hasPlates: Boolean = false) derives CanEqual


object WallCustom {
  import GeoBox.ofLand as box

  private[houses] def colors(rgb: Int*): ArraySeq[LinearColor] = rgb.to(ArraySeq).map(one => LinearColor.ofSrgb((one >> 16 & 255) / 255.0, (one >> 8 & 255) / 255.0, (one & 255) / 255.0))

  private val redBricks = colors(0x8f5443, 0x9c6248, 0x7d4a3d, 0xa67a5c, 0xb09a7c, 0x8a5b4a, 0x9a8468)
  private val londonBricks = colors(0x7a4b3b, 0x84583f, 0x6b4438, 0x9a8260, 0x8c7352, 0x76493a, 0x80563f)
  private val darkBricks = colors(0x6e4236, 0x7d4a3c, 0x5f3c33, 0x8a5a48, 0x74493b, 0x9a7f66)
  /** pressed of lime and sand, and red ones */
  private val paleBricks = colors(0xc4beb0, 0xb8b2a6, 0xcdc6b4, 0xa87a62, 0x9a6650, 0xc2b494)
  private val paintedBoards = colors(0xd8d6cf, 0xc9c4b4, 0x9fabb0, 0xb7b09a, 0xd9d2bd, 0x8f9a8c, 0xa8a49c, 0x7f8b94)
  /** red of the mines of copper, ochre, white */
  private val northernBoards = colors(0x7c3329, 0x86382c, 0x73302a, 0xc9a35c, 0xd6d3ca, 0xbfa777, 0x9aa49c)
  private val easternBoards = colors(0x7d6248, 0x6f5a45, 0x8a7253, 0x5f7f86, 0x6e8a6c, 0xb59a5c, 0x8c4f3c)

  /** old ones of the north and of the middle of Europe */
  val brownTiles: ArraySeq[LinearColor] = ArraySeq(LinearColor(0.165, 0.055, 0.028), LinearColor(0.125, 0.048, 0.027), LinearColor(0.18, 0.066, 0.034), LinearColor(0.095, 0.043, 0.028), LinearColor(0.14, 0.066, 0.038), LinearColor(0.115, 0.038, 0.023))
  /** of the south, burnt to orange and bleached by the sun */
  val terracotta: ArraySeq[LinearColor] = ArraySeq(LinearColor(0.30, 0.122, 0.062), LinearColor(0.26, 0.098, 0.048), LinearColor(0.32, 0.150, 0.085), LinearColor(0.225, 0.090, 0.050), LinearColor(0.28, 0.135, 0.082), LinearColor(0.245, 0.108, 0.060))

  /** of the middle of Europe */
  val usual: WallCustom = WallCustom(colors(0xd9bf86, 0xcda66a, 0xd9cdb2, 0xc08f6c, 0xcfa391, 0xa3ad8c, 0xdfdacb, 0xb08063, 0x9fa9ad, 0xdcb978, 0xb9b0a3, 0xbf9a62, 0xd8d4c8, 0x9c8f7c, 0xc58d74, 0xc9c4a4))

  /** by boxes around lands, the first that has the place: coarse at borders. Null is no place. */
  def at(place: GeoPoint | Null): WallCustom = if (place == null) usual else lands.find((boxes, _) => boxes.exists(_.contains(place))).fold(usual)(_(1))

  private val white = colors(0xdeDAD0, 0xd6d1c4, 0xe0dcd2, 0xcfc8b8, 0xd9d2c0, 0xc9bda4)

  private val lands: ArraySeq[(ArraySeq[GeoBox], WallCustom)] = ArraySeq(
    // Britain and Ireland
    ArraySeq(box(49.9, 61, -11, 1.8)) -> WallCustom(colors(0xd9d4c6, 0xcfc8b6, 0xdedad0, 0xc9bfa8, 0xbfb8aa), ofBrick = 0.78, londonBricks, ofBeams = 0.03),
    // the Low Countries and the north of Germany
    ArraySeq(box(50.7, 53.7, 2.5, 7.2), box(52.6, 54.9, 7.2, 11.5)) -> WallCustom(colors(0xd6d1c4, 0xcac3b2, 0xb9b3a6, 0xdcd8cc), ofBrick = 0.82, darkBricks),
    // Denmark
    ArraySeq(box(54.9, 57.8, 8, 12.75)) -> WallCustom(colors(0xd2a24e, 0xc98a4a, 0xd9cdb0, 0xb9694c, 0xd8d4c6, 0xc7b182), ofBrick = 0.45, redBricks, ofBeams = 0.10),
    // Normandy
    ArraySeq(box(48.4, 50, -2, 1.7)) -> WallCustom(colors(0xcfc5ae, 0xc4b89e, 0xd6cfbe, 0xb9ad98), ofBrick = 0.15, ofBeams = 0.18),
    // the rest of the north of France: pale stone
    ArraySeq(box(46.5, 50.7, -5.2, 6.9)) -> WallCustom(colors(0xd2c6aa, 0xc9bb9c, 0xd8cfb8, 0xc0b498, 0xcdc4b0, 0xd5cbb0), ofBrick = 0.06),
    // Alsace and Germany
    ArraySeq(box(47.5, 52.6, 6.9, 12.1)) -> usual.copy(ofBeams = 0.16),
    // Scandinavia and Finland
    ArraySeq(box(55, 71.5, 11, 24.2), box(57.8, 71.5, 4.5, 11), box(59.8, 71.5, 21, 29)) -> WallCustom(colors(0xd2b070, 0xc79a5c, 0xd9cfb4, 0xc08a68, 0xd6d0c0, 0xb9a988, 0xcbb890), ofBrick = 0.10, ofWood = 0.65, boards = northernBoards),
    // the Baltic lands
    ArraySeq(box(53.9, 59.7, 20.9, 28.1)) -> usual.copy(ofWood = 0.25, boards = northernBoards, hasPlates = true),
    // the east of Europe, Siberia, Kazakhstan
    ArraySeq(box(44.4, 78, 23.5, 180), box(43, 44.4, 33, 97), box(60, 72, -180, -168)) -> WallCustom(colors(0xdcc07c, 0xd4b06a, 0xe0d2a8, 0xd9d3c4, 0xcfa86c, 0xc9b896, 0xd8c9a0, 0xc79a80, 0xb7c0ae, 0xd6cfc0), ofBrick = 0.28, paleBricks, ofWood = 0.45, boards = easternBoards, hasPlates = true),
    // Venice and the plain of the Po
    ArraySeq(box(44.2, 46, 7, 13.9)) -> WallCustom(colors(0xc98a62, 0xc47a5a, 0xd2a878, 0xd9bb8c, 0xb96f54, 0xcfa07c, 0xd8c8a8, 0xc79468, 0xd3b49a, 0xcbbfa8), ofBrick = 0.12, colors(0xa06a50, 0x96604a, 0xad7a5c), tiles = terracotta),
    // the south of the Balkans, of Italy and of Spain, the islands: white
    ArraySeq(box(35, 38.9, -9.6, 30), box(38.9, 41, 19, 26.5)) -> WallCustom(white, ofBrick = 0.03, tiles = terracotta),
    // the rest of the Mediterranean
    ArraySeq(box(38.9, 44.4, -9.6, 30)) -> WallCustom(colors(0xd6bd92, 0xcfa878, 0xdccdac, 0xc99870, 0xd9d2c0, 0xc4ac84, 0xd8b48c, 0xcdbf9f), ofBrick = 0.08, tiles = terracotta),
    // North Africa and the Near East, Iran, India
    ArraySeq(box(7.5, 39, -17.5, 92)) -> WallCustom(white ++ colors(0xc9b48c, 0xbfa67c, 0xd0bf9c), ofBrick = 0.08),
    // Japan, China, Korea
    ArraySeq(box(21, 45.6, 97, 146)) -> WallCustom(colors(0xcfcac0, 0xbdb8ae, 0xd8d4cb, 0xa9a59c, 0xc4b8a2, 0x9c968c), ofBrick = 0.06, ofWood = 0.12, boards = colors(0x5f5146, 0x7a6a5a, 0x8c8074)),
    // California and the south-west: stucco and painted boards
    ArraySeq(box(29.4, 42, -125, -102.5)) -> WallCustom(colors(0xdcd6c6, 0xd3c4a4, 0xcdb890, 0xd9ccb4, 0xb9bfb6, 0xc7a98c, 0xc3c6c4), ofBrick = 0.05, ofWood = 0.45),
    // the rest of North America
    ArraySeq(box(25, 72, -168, -52)) -> WallCustom(colors(0xd3cdbf, 0xc4bba8, 0xb4aca0, 0xd8d2c4), ofBrick = 0.25, redBricks, ofWood = 0.65))
}
