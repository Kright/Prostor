package me.kright.prostor.smoke

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.{EyeSlices, Illuminance}
import me.kright.prostor.vulkan.struct.*

/** What the passes of smoke read; what they write is in their pushes. Places are in metres from the origin of the frame.
 *
 * @param unlike the hue
 * @param low    with `high` a box around all puffs
 * @param ground its height under the eye
 * @param sun    the first light of the environment
 * @param cabins where no smoke is, `cabinCount` of them
 * @param isTinted whether the image `tints` is written, for some smoke is not white */
private[smoke] final case class SmokeData(puffs: GpuAddress[GpuPuff], unlike: SmokeUnlike, cells: SmokeCells,
                                          low: Pga3dVector, count: Int,
                                          high: Pga3dVector, ground: Float,
                                          toSun: Pga3dVector, pad1: Pad[4] = Pad(),
                                          sun: Illuminance, cabinCount: Int,
                                          map: EyeSlices, cabins: GpuAddress[SmokeCabin], isTinted: Int, pad2: Pad[4] = Pad()) derives GpuStruct

/** how much more of red and blue is stopped than by [[SmokeHue.fine]], of green */
private[smoke] final case class SmokeUnlike(red: Double, blue: Double) derives CanEqual

/** a box in its own axes, unit vectors; metres */
private[smoke] final case class SmokeCabin(center: Pga3dVector, halfWidth: Float, right: Pga3dVector, halfHeight: Float, up: Pga3dVector, halfLength: Float,
                                           ahead: Pga3dVector, pad: Pad[4] = Pad()) derives GpuStruct

/** the levels of the grid, `count` of them, from the finest one */
private[smoke] final case class SmokeCells(levels: GpuAddress[SmokeLevel], linear: GpuSampler, count: Int) derives GpuStruct

/** cells of one size around the eye
 *
 * @param share of what is read where the level is, the rest is of the next one; with 0 nothing is written into its cells */
private[smoke] final case class SmokeLevel(corner: Pga3dVector, cell: Float, share: Float, pad: Pad[12] = Pad()) derives GpuStruct

/** What a surface reads.
 *
 * @param below  the data of the environment without smoke
 * @param count  of puffs: with 0 nothing after it is written, and nothing of it is read
 * @param whole  the way through all smoke by the map, the light in xyz and what is let through in w
 * @param volume the same up to the end of each slice, half as fine
 * @param light  of the cells: what they scatter to the eye in xyz, the share of the sun in w
 * @param density of the cells in x, 1/m, for those who go through them
 * @param things  the share of the sun that things let through to a cell, if it `isShaded`
 * @param tints   of the cells, if smoke `isTinted`: the colour times the extinction in xyz, the extinction in w
 * @param evenness of [[PuffRows]]: cells have no billows, and whose way goes through them multiplies their depth by it
 * @param unlike the hue */
private[smoke] final case class SmokeSeen(below: GpuUntypedAddress, count: Int, whole: GpuTexture,
                                          volume: GpuTexture, light: GpuTexture, castsShadow: Int, density: GpuTexture, cells: SmokeCells,
                                          map: EyeSlices,
                                          low: Pga3dVector, things: GpuTexture, high: Pga3dVector, isShaded: Int,
                                          toSun: Pga3dVector, tints: GpuTexture, sun: Illuminance, isTinted: Int, evenness: Float, pad: Pad[4] = Pad(), unlike: SmokeUnlike) derives GpuStruct

/** the beginning of a [[SmokeSeen]] without puffs */
private[smoke] final case class NoSmokeSeen(below: GpuUntypedAddress, count: Int, pad: Pad[4] = Pad()) derives GpuStruct
