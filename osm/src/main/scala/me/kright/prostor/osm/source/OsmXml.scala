package me.kright.prostor.osm.source

import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*

import java.io.InputStream
import javax.xml.stream.{XMLInputFactory, XMLStreamConstants, XMLStreamException, XMLStreamReader}
import scala.collection.immutable.ArraySeq

/** The format of openstreetmap.org, `.osm`. */
private[osm] object OsmXml {
  /** @param stream is not closed */
  def read(stream: InputStream): OsmMap = {
    val factory = XMLInputFactory.newDefaultFactory.nn
    // a file of anybody opens no other file and no address
    factory.setProperty(XMLInputFactory.SUPPORT_DTD, false)
    factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false)
    try new OsmXmlReader(factory.createXMLStreamReader(stream).nn).read() catch {
      case e: XMLStreamException => throw new OsmException(s"no XML of OpenStreetMap: ${e.getMessage}", e)
    }
  }
}


private final class OsmXmlReader(xml: XMLStreamReader) {
  private val nodes = ArraySeq.newBuilder[OsmNode]
  private val ways = ArraySeq.newBuilder[OsmWay]
  private val relations = ArraySeq.newBuilder[OsmRelation]
  private var box: GeoBox | Null = null
  private var isMap = false

  def read(): OsmMap = {
    while (xml.hasNext) {
      if (xml.next() == XMLStreamConstants.START_ELEMENT) xml.getLocalName.nn match {
        case "osm" => isMap = true
        case "bounds" => box = GeoBox.ofDegrees(south = number("minlat"), west = number("minlon"), north = number("maxlat"), east = number("maxlon"))
        case "node" => readNode()
        case "way" => readWay()
        case "relation" => readRelation()
        case _ =>
      }
    }
    if (!isMap) throw new OsmException("no XML of OpenStreetMap: it has no element <osm>")
    new OsmMap(nodes.result(), ways.result(), relations.result(), box)
  }

  private def readNode(): Unit = {
    val id = whole("id")
    // one that was deleted has no place
    val place = if (xml.getAttributeValue(null, "lat") == null) null else GeoPoint(Math.toRadians(number("lat")), Math.toRadians(number("lon")))
    val tags = readInside("node")(_ => ())
    if (place != null) nodes += OsmNode(id, place, tags)
  }

  private def readWay(): Unit = {
    val id = whole("id")
    val ofWay = ArraySeq.newBuilder[Long]
    val tags = readInside("way")(name => if (name == "nd") ofWay += whole("ref"))
    ways += OsmWay(id, ofWay.result(), tags)
  }

  private def readRelation(): Unit = {
    val id = whole("id")
    val members = ArraySeq.newBuilder[OsmMember]
    val tags = readInside("relation") { name =>
      if (name == "member") {
        val kind = text("type") match {
          case "node" => OsmKind.Node
          case "way" => OsmKind.Way
          case "relation" => OsmKind.Relation
          case other => throw new XMLStreamException(s"a member of the kind $other", xml.getLocation)
        }
        members += OsmMember(OsmId(kind, whole("ref")), text("role"))
      }
    }
    relations += OsmRelation(id, members.result(), tags)
  }

  /** to the end of the element; its tags */
  private def readInside(element: String)(other: String => Unit): Map[String, String] = {
    val tags = Map.newBuilder[String, String]
    while (!(xml.next() == XMLStreamConstants.END_ELEMENT && xml.getLocalName == element)) {
      if (xml.isStartElement) xml.getLocalName.nn match {
        case "tag" => tags += text("k") -> text("v")
        case name => other(name)
      }
    }
    tags.result()
  }

  private def text(attribute: String): String =
    Option(xml.getAttributeValue(null, attribute)).getOrElse(throw new XMLStreamException(s"<${xml.getLocalName}> has no $attribute", xml.getLocation))

  private def whole(attribute: String): Long =
    text(attribute).toLongOption.getOrElse(throw new XMLStreamException(s"$attribute of <${xml.getLocalName}> is ${text(attribute)}", xml.getLocation))

  private def number(attribute: String): Double =
    text(attribute).toDoubleOption.getOrElse(throw new XMLStreamException(s"$attribute of <${xml.getLocalName}> is ${text(attribute)}", xml.getLocation))
}
