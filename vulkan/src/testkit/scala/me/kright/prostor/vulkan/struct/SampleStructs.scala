package me.kright.prostor.vulkan.struct

import me.kright.gametools.pga3d.{Pga3dPlane, Pga3dPoint, Pga3dRotor, Pga3dVector}

final case class Uv(u: Double, v: Double) derives CanEqual

final case class LinearRgb(r: Double, g: Double, b: Double) derives CanEqual

final case class ObjectRecord(cell: IVec3, mesh: Int, offset: Pga3dVector, radius: Float, rotation: Pga3dRotor) derives GpuStruct, CanEqual

final case class PointRecord(place: Pga3dPoint, radius: Float) derives GpuStruct, CanEqual

final case class Scalars(a: Float, b: Int, c: UInt, d: Float) derives GpuStruct, CanEqual

final case class Vectors(uv: Uv, tile: IVec2, colour: LinearRgb, x: Float, cell: IVec3, y: Int, plane: Pga3dPlane, four: IVec4)
  derives GpuStruct, CanEqual

final case class Padded(a: Float, pad0: Pad[12], colour: LinearRgb, pad1: Pad[4], b: Int, pad2: Pad[4], uv: Uv, c: Int, pad3: Pad[12])
  derives GpuStruct, CanEqual

final case class Matrices(scale: Float, mesh: Int, uv: Uv, toClip: Mat4, affine: Affine3x4) derives GpuStruct

final case class Range(first: Int, count: Int) derives GpuStruct, CanEqual

final case class Nested(before: Float, range: Range, x: Float, point: PointRecord, after: Range, again: Range) derives GpuStruct, CanEqual

final case class NestedTwice(nested: Nested, range: Range, pad: Pad[8], record: PointRecord) derives GpuStruct, CanEqual

final case class Arrays(planes: FixedArray[Pga3dPlane, 6],
                        weights: FixedArray[Float, 3],
                        x: Float,
                        uvs: FixedArray[Uv, 2],
                        ranges: FixedArray[Range, 3],
                        pad: Pad[8],
                        points: FixedArray[PointRecord, 2],
                        table: FixedArray[FixedArray[Int, 4], 3]) derives GpuStruct

final case class Material(albedo: GpuTexture, layers: GpuTextureArray, trilinear: GpuSampler, target: GpuStorageImage) derives GpuStruct, CanEqual

final case class CullPush(points: GpuAddress[PointRecord], ranges: GpuOutput[Range], count: GpuOutput[Int], total: Int, pad: Pad[4] = Pad())
  derives GpuStruct, CanEqual

final case class TreeNode(next: GpuAddress[TreeNode], x: Float, y: Float) derives GpuStruct, CanEqual

final case class Roots(first: GpuAddress[TreeNode], others: FixedArray[GpuAddress[TreeNode], 2]) derives GpuStruct

final case class ForeignPush(id: Int, pad: Pad[4], data: GpuUntypedAddress) derives GpuStruct, CanEqual

final case class Checked(x: Int) derives GpuStruct, CanEqual {
  require(x > 0, s"x = $x")
}

final case class Scaled(x: Float) extends AnyVal derives GpuStruct {
  def x(scale: Float): Float = x * scale
}

final case class Summed(x: Int) derives GpuStruct, CanEqual


object Summed {
  def apply(a: Int, b: Int, c: Int): Summed = new Summed(a + b + c)
}


trait InheritedCode {
  InheritedCode.runs += 1
}


object InheritedCode {
  var runs = 0
}

final case class Inherited(x: Int) extends InheritedCode derives GpuStruct

final case class Pair[A](a: A, b: A)

given floatPair: GpuStruct[Pair[Float]] = GpuStruct.derived
given intPair: GpuStruct[Pair[Int]] = GpuStruct.derived


object North {
  final case class Item(x: Float) derives GpuStruct
}


object South {
  final case class Item(x: Int) derives GpuStruct
}

final case class BothItems(north: North.Item, south: South.Item) derives GpuStruct

final case class BothItemAddresses(north: GpuAddress[North.Item], south: GpuAddress[South.Item]) derives GpuStruct
