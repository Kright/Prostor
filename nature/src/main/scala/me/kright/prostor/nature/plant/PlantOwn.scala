package me.kright.prostor.nature.plant

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.nature.{GroundView, WindView}
import me.kright.prostor.nature.scatter.ScatterEye
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, Pad}

/** the parameters of the material of a plant
 *
 * @param ground     for the darkness of a wood, if `isShaded`
 * @param ball       the middle of the ball to which the scene measures the distance of a plant, by which it chooses a version, and `ballRadius`
 * @param middle     metres over the ground of what is in the middle of its pictures
 * @param halfWidth  metres from there to the edge of one
 * @param thicker    of the alpha of its pictures for each smaller mip: a trunk is thinner than a texel there
 * @param through    the share of light that comes through a crown in its pictures: its leaves face all ways, a picture one
 * @param crownFrom  metres over the ground
 * @param ofLeaves   with `ofWood` the [[PlantWays]] of its corners
 * @param second     the error of its second version, metres, as the scene is told; so are `third` and `fourth`
 * @param isFollowed 0 until `from` is told: then its versions do not go over into one another
 * @param isBlown    0 until `wind` is told
 * @param isThinned  0 until `eye` is told
 * @param isShaded   0 without a `ground` */
private[nature] final case class PlantOwn(wind: GpuAddress[WindView], eye: GpuAddress[ScatterEye], ground: GpuAddress[GroundView], from: GpuAddress[PlantsEyeView], ball: Pga3dVector, ballRadius: Float,
                                          middle: Float, halfWidth: Float, halfHeight: Float, thicker: Float, through: Float, crownFrom: Float, ofLeaves: Float, ofWood: Float,
                                          second: Float, third: Float, fourth: Float, isFollowed: Int, isBlown: Int, isThinned: Int, isShaded: Int, pad: Pad[4] = Pad()) derives GpuStruct
