package me.kright.prostor.importer.cache

import me.kright.gametools.flatarray.{FlatArray, FlatDoubleSerializer}
import me.kright.prostor.importer.given
import me.kright.prostor.model.{MeshLod, Placement}

import java.io.{DataInputStream, DataOutput}
import java.nio.charset.StandardCharsets.UTF_8
import scala.collection.immutable.ArraySeq
import scala.compiletime.{constValue, erasedValue, summonFrom}
import scala.deriving.Mirror

/** How a value lies in a [[SealedBlock]]. What is read is as wrong as the bytes are: a value that its class refuses is an `IllegalArgumentException`,
 * bytes that end too early an `EOFException`. */
trait PackedCodec[T] {
  /** the names and the types of all that is in it, so that another layout is known as another */
  def layout: String

  def write(value: T, out: DataOutput): Unit

  def read(in: DataInputStream): T
}

/** `derives PackedCodec` takes a case class or an enum by its fields and cases, those of other libraries inside it too. */
object PackedCodec {
  def apply[T](layout: String)(write: (T, DataOutput) => Unit)(read: DataInputStream => T): PackedCodec[T] = {
    val (name, writing, reading) = (layout, write, read)
    new PackedCodec[T] {
      override val layout: String = name

      override def write(value: T, out: DataOutput): Unit = writing(value, out)

      override def read(in: DataInputStream): T = reading(in)
    }
  }

  given PackedCodec[Int] = PackedCodec[Int]("Int")((value, out) => out.writeInt(value))(_.readInt())
  given PackedCodec[Long] = PackedCodec[Long]("Long")((value, out) => out.writeLong(value))(_.readLong())
  given PackedCodec[Double] = PackedCodec[Double]("Double")((value, out) => out.writeDouble(value))(_.readDouble())
  given PackedCodec[Boolean] = PackedCodec[Boolean]("Boolean")((value, out) => out.writeBoolean(value))(_.readBoolean())
  given bytes: PackedCodec[Array[Byte]] = PackedCodec[Array[Byte]]("Bytes") { (value, out) =>
    out.writeInt(value.length)
    out.write(value)
  }(in => in.readNBytes(count(in, leastBytes = 1)))
  given PackedCodec[String] = PackedCodec[String]("String")((value, out) => bytes.write(value.getBytes(UTF_8), out))(in => new String(bytes.read(in), UTF_8))

  given [T](using element: PackedCodec[T]): PackedCodec[ArraySeq[T]] = PackedCodec[ArraySeq[T]](s"[${element.layout}]") { (values, out) =>
    out.writeInt(values.size)
    values.foreach(element.write(_, out))
  }(in => ArraySeq.untagged.fill(count(in, leastBytes = 1))(element.read(in)))

  given [T](using text: PackedCodec[String], element: PackedCodec[T]): PackedCodec[Map[String, T]] = PackedCodec[Map[String, T]](s"by name [${element.layout}]") { (map, out) =>
    out.writeInt(map.size)
    for ((name, value) <- map) {
      text.write(name, out)
      element.write(value, out)
    }
  }(in => ArraySeq.untagged.fill(count(in, leastBytes = 4))((text.read(in), element.read(in))).toMap)

  given placements(using one: FlatDoubleSerializer[Placement]): PackedCodec[FlatArray[Placement]] =
    PackedCodec[FlatArray[Placement]](s"${one.size} doubles a placement") { (values, out) =>
      out.writeInt(values.size)
      for (i <- 0 until values.size * one.size) out.writeDouble(values.array(i))
    } { in =>
      val size = count(in, leastBytes = 8 * one.size)
      val values = new FlatArray[Placement](Array.fill(size * one.size)(in.readDouble()), size)
      // each is made once, for `Placement` refuses a wrong scale
      values.foreach(_ => ())
      values
    }

  given PackedCodec[MeshLod] = derived

  given copies: PackedCodec[FlatArray[Placement] | Null] = orNull(placements)

  def orNull[T](codec: PackedCodec[T]): PackedCodec[T | Null] =
    PackedCodec[T | Null](s"${codec.layout} or null") { (value, out) =>
      out.writeBoolean(value != null)
      if (value != null) codec.write(value, out)
    }(in => if (in.readBoolean()) codec.read(in) else null)

  inline def derived[T](using mirror: Mirror.Of[T]): PackedCodec[T] = {
    val name = constValue[mirror.MirroredLabel]
    val names = labels[mirror.MirroredElemLabels]
    val codecs = codecsOf[mirror.MirroredElemTypes]
    inline mirror match {
      case product: Mirror.ProductOf[T] => ofProduct(name, names, codecs)(product.fromProduct(_))
      case sum: Mirror.SumOf[T] => ofSum(name, codecs)(sum.ordinal(_))
    }
  }

  private inline def labels[Names <: Tuple]: List[String] = inline erasedValue[Names] match {
    case _: EmptyTuple => Nil
    case _: (name *: rest) => constValue[name].toString :: labels[rest]
  }

  private inline def codecsOf[Types <: Tuple]: List[PackedCodec[?]] = inline erasedValue[Types] match {
    case _: EmptyTuple => Nil
    case _: (first *: rest) => codecOf[first] :: codecsOf[rest]
  }

  private inline def codecOf[T]: PackedCodec[T] = summonFrom {
    case codec: PackedCodec[T] => codec
    case mirror: Mirror.Of[T] => derived[T](using mirror)
  }

  private def ofProduct[T](name: String, names: List[String], codecs: List[PackedCodec[?]])(make: Product => T): PackedCodec[T] = {
    val parts = codecs.toArray.asInstanceOf[Array[PackedCodec[Any]]]
    PackedCodec[T](names.zip(parts).map((field, codec) => s"$field: ${codec.layout}").mkString(s"$name(", ", ", ")")) { (value, out) =>
      val fields = value.asInstanceOf[Product]
      for (i <- parts.indices) parts(i).write(fields.productElement(i), out)
    }(in => make(Tuple.fromArray(parts.map(_.read(in)))))
  }

  private def ofSum[T](name: String, codecs: List[PackedCodec[?]])(ordinal: T => Int): PackedCodec[T] = {
    val cases = codecs.toArray.asInstanceOf[Array[PackedCodec[T]]]
    PackedCodec[T](cases.map(_.layout).mkString(s"$name(", " | ", ")")) { (value, out) =>
      out.writeByte(ordinal(value))
      cases(ordinal(value)).write(value, out)
    } { in =>
      val number = in.readUnsignedByte()
      require(number < cases.length, s"$name has no case $number")
      cases(number).read(in)
    }
  }

  /** what is written wrong must not ask for more memory than its file has bytes */
  private def count(in: DataInputStream, leastBytes: Int): Int = {
    val count = in.readInt()
    require(count >= 0 && count.toLong * leastBytes <= in.available, s"$count elements in ${in.available} bytes")
    count
  }
}
