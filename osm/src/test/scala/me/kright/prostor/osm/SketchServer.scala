package me.kright.prostor.osm

import com.sun.net.httpserver.{HttpExchange, HttpServer}
import me.kright.prostor.osm.source.MapServer
import me.kright.prostor.region.GeoBox

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.{InetAddress, InetSocketAddress, URLDecoder}
import java.nio.charset.StandardCharsets.UTF_8
import java.time.Duration
import java.util.concurrent.ConcurrentLinkedQueue
import javax.imageio.ImageIO
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*

/** Answers as Overpass does, out of a map that is drawn by hand, and gives heights of a plain; it writes down what it was asked.
 *
 * @param map    may be another one later
 * @param height metres of the plain, whole */
final class SketchServer(@volatile var map: OsmMap, height: Int = 10) extends AutoCloseable {
  private val http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress, 0), 0).nn
  private val boxes, lands = new ConcurrentLinkedQueue[GeoBox]
  private lazy val plain = SketchServer.plain(height)
  http.createContext("/api", exchange => answer(exchange, answerTo(URLDecoder.decode(new String(exchange.getRequestBody.nn.readAllBytes, UTF_8), UTF_8).nn).getBytes(UTF_8).nn))
  http.createContext("/heights", exchange => answer(exchange, plain))
  http.start()

  /** what the map was asked for */
  def asked: ArraySeq[GeoBox] = ArraySeq.from(boxes.asScala)

  /** what the land around places was asked for */
  def askedOfLand: ArraySeq[GeoBox] = ArraySeq.from(lands.asScala)

  /** who asks it as a program does the real ones */
  def client: MapServer = new MapServer(_ => (), overpass = Vector(s"$address/api"), rest = Duration.ofMillis(1), terrain = s"$address/heights")

  override def close(): Unit = http.stop(0)

  private def address: String = s"http://127.0.0.1:${http.getAddress.getPort}"

  private def answer(exchange: HttpExchange, body: Array[Byte]): Unit = {
    exchange.sendResponseHeaders(200, body.length)
    exchange.getResponseBody.nn.write(body)
    exchange.close()
  }

  private def answerTo(question: String): String = {
    val sides = SketchServer.box.findFirstMatchIn(question).get.subgroups.map(_.nn.toDouble)
    val box = GeoBox.ofDegrees(sides(0), sides(1), sides(2), sides(3))
    val counts = "out count".r.findAllIn(question).length
    (if (counts > 0) lands else boxes).add(box)

    val (within, all) = (map.nodes.filter(node => box.contains(node.place)), map)
    val inBox = within.map(_.id).toSet
    val touching = all.ways.filter(_.nodes.exists(inBox.contains))
    val relations = all.relations.filter(_.members.exists(member => touching.exists(_.id == member.of.number)))
    val members = relations.flatMap(_.members).map(_.of.number).toSet
    val ways = all.ways.filter(way => touching.contains(way) || members.contains(way.id))
    val nodes = ways.flatMap(_.nodes).toSet

    def tags(of: Map[String, String]): String = of.map((key, value) => s""""$key": "$value"""").mkString("{", ", ", "}")

    val told = all.nodes.filter(node => nodes.contains(node.id) || inBox.contains(node.id)).map(node => s"""{"type": "node", "id": ${node.id}, "lat": ${node.place.latitudeDegrees}, "lon": ${node.place.longitudeDegrees}, "tags": ${tags(if (inBox.contains(node.id)) node.tags else Map.empty)}}""") ++
      ways.map(way => s"""{"type": "way", "id": ${way.id}, "nodes": ${way.nodes.mkString("[", ", ", "]")}, "tags": ${tags(if (touching.contains(way)) way.tags else Map.empty)}}""") ++
      relations.map(relation => s"""{"type": "relation", "id": ${relation.id}, "tags": ${tags(relation.tags)}, "members": ${relation.members.map(member => s"""{"type": "way", "ref": ${member.of.number}, "role": "${member.role}"}""").mkString("[", ", ", "]")}}""") ++
      ArraySeq.fill(counts)("""{"type": "count", "id": 0, "tags": {"total": "0"}}""")
    told.mkString("{\"elements\": [", ",\n", "]}")
  }
}


private object SketchServer {
  private val box = """\((-?[\d.]+),(-?[\d.]+),(-?[\d.]+),(-?[\d.]+)\)""".r

  /** a tile of heights */
  private def plain(height: Int): Array[Byte] = {
    val picture = new BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB)
    for (x <- 0 until 256; y <- 0 until 256) picture.setRGB(x, y, 128 << 16 | height << 8)
    val bytes = new ByteArrayOutputStream
    ImageIO.write(picture, "png", bytes)
    bytes.toByteArray.nn
  }
}
