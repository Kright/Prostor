package me.kright.prostor.vulkan

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.vulkan.struct.*

final case class Particle(cell: IVec3, id: Int, place: Pga3dVector, radius: Float, weights: FixedArray[Float, 4]) derives GpuStruct

final case class Seen(sum: Pga3dVector, id: Int) derives GpuStruct, CanEqual

final case class ParticlePush(particles: GpuAddress[Particle], seen: GpuOutput[Seen], total: Int, scale: Float) derives GpuStruct

final case class Link(next: GpuAddress[Link], value: Int, pad: Pad[4] = Pad()) derives GpuStruct

final case class Chain(first: GpuAddress[Link], count: Int, pad: Pad[4] = Pad()) derives GpuStruct

/** [[Chain]] stands here by value and behind an address, and refers to a structure that refers to itself */
final case class ChainPush(own: Chain, others: GpuAddress[Chain], sums: GpuOutput[Int]) derives GpuStruct

final case class LongPush(sums: GpuOutput[Int], values: FixedArray[Int, 32]) derives GpuStruct

final case class PicturePush(picture: GpuTexture, layers: GpuTextureArray, near: GpuSampler, wrapped: GpuSampler,
                             result: GpuOutput[Int], picks: GpuAddress[GpuPick]) derives GpuStruct

/** @param from the last mip, or what else `to` is made of */
final case class StorePush(from: GpuTexture, to: GpuStorageImage) derives GpuStruct

final case class GpuPick(picture: GpuTexture) derives GpuStruct

final case class CountPush(sums: GpuOutput[Int], value: Int, pad: Pad[4] = Pad()) derives GpuStruct

/** all of the 128 bytes */
final case class FullPush(sums: GpuOutput[Int], values: FixedArray[Int, 30]) derives GpuStruct

final case class SampledPush(sums: GpuOutput[Int], linear: GpuSampler, place: Int, value: Int, pad: Pad[4]) derives GpuStruct

final case class AddPush(from: GpuAddress[Int], to: GpuOutput[Int], count: Int, added: Int) derives GpuStruct

/** what stands in transient memory and refers to more: behind an address, by a handle, through one more structure like it */
final case class Hop(numbers: GpuAddress[Int], next: GpuAddress[Hop], picture: GpuTexture, pad: Pad[4] = Pad()) derives GpuStruct

final case class HopPush(hop: GpuAddress[Hop], to: GpuOutput[Int]) derives GpuStruct

final case class UntypedPush(data: GpuUntypedAddress, to: GpuOutput[Int]) derives GpuStruct

/** a vertex with a colour of its own, in the coordinates of the picture */
final case class DrawCorner(x: Float, y: Float, z: Float, w: Float, red: Float, green: Float, blue: Float, alpha: Float) derives GpuStruct

final case class CornersPush(corners: GpuAddress[DrawCorner]) derives GpuStruct

/** @param samples the bits of those that are drawn */
final case class MaskPush(corners: GpuAddress[DrawCorner], samples: Int, pad: Pad[4] = Pad()) derives GpuStruct

final case class TexturePush(corners: GpuAddress[DrawCorner], picture: GpuTexture, near: GpuSampler) derives GpuStruct

final case class DrawStoresPush(corners: GpuAddress[DrawCorner], to: GpuStorageImage, pad: Pad[4] = Pad()) derives GpuStruct

final case class CountedPush(corners: GpuAddress[DrawCorner], count: GpuOutput[Int]) derives GpuStruct
