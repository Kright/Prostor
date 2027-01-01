package me.kright.prostor.osm

import me.kright.prostor.osm.source.*
import me.kright.prostor.region.*
import org.scalatest.funsuite.AnyFunSuite

import java.io.ByteArrayInputStream

class OsmXmlSuite extends AnyFunSuite {
  private val xml =
    """<?xml version="1.0" encoding="UTF-8"?>
      |<osm version="0.6" generator="a hand">
      |  <bounds minlat="50.0" minlon="14.0" maxlat="50.01" maxlon="14.02"/>
      |  <node id="1" lat="50.001" lon="14.001" version="3"><tag k="natural" v="tree"/><tag k="name" v="&#x17D;i&#382;ka &amp; co"/></node>
      |  <node id="2" lat="50.002" lon="14.002"/>
      |  <node id="3" visible="false"/>
      |  <way id="7"><nd ref="1"/><nd ref="2"/><tag k="highway" v="residential"/></way>
      |  <relation id="7"><member type="way" ref="7" role="outer"/><member type="node" ref="2" role=""/><tag k="type" v="multipolygon"/></relation>
      |</osm>""".stripMargin

  private val json =
    """{"version": 0.6, "osm3s": {"copyright": "none"}, "elements": [
      |{"type": "node", "id": 1, "lat": 50.001, "lon": 14.001, "tags": {"natural": "tree", "name": "Žižka & co"}},
      |{"type": "node", "id": 2, "lat": 50.002, "lon": 14.002},
      |{"type": "way", "id": 7, "nodes": [1, 2], "tags": {"highway": "residential"}},
      |{"type": "relation", "id": 7, "members": [{"type": "way", "ref": 7, "role": "outer"}, {"type": "node", "ref": 2, "role": ""}], "tags": {"type": "multipolygon"}}
      |]}""".stripMargin

  private def ofXml(text: String): OsmMap = OsmXml.read(new ByteArrayInputStream(text.getBytes("UTF-8")))

  private def ofJson(text: String): OsmMap = OverpassJson.read(new ByteArrayInputStream(text.getBytes("UTF-8")))

  test("XML and the JSON of Overpass give the same map") {
    val (one, other) = (ofXml(xml), ofJson(json))

    assert(one.nodes == other.nodes && one.ways == other.ways && one.relations == other.relations)
    assert(one.nodes.length == 2 && one.nodes(0).tags("name") == "Žižka & co")
    assert(one.bounds == GeoBox.ofDegrees(south = 50, west = 14, north = 50.01, east = 14.02))
    assert(other.bounds.middle == GeoPoint.ofDegrees(50.0015, 14.0015) || Math.abs(other.bounds.middle.latitudeDegrees - 50.0015) < 1e-9)
  }

  test("a file opens no other file") {
    val evil = """<?xml version="1.0"?><!DOCTYPE osm [<!ENTITY all SYSTEM "file:///etc/hostname">]><osm><node id="1" lat="50" lon="14"><tag k="name" v="x"/>&all;</node></osm>"""
    val read = try ofXml(evil).nodes.map(_.tags).toString catch { case e: OsmException => e.getMessage.nn }
    assert(!read.contains(java.net.InetAddress.getLocalHost.getHostName))
  }

  test("what is no map is refused with a word") {
    assert(intercept[OsmException](ofXml("<html></html>")).getMessage.nn.contains("<osm>"))
    assert(intercept[OsmException](ofXml("<osm><node id=\"x\"/></osm>")).getMessage.nn.contains("id of <node> is x"))
    assert(intercept[OsmException](ofJson("""{"elements": [], "remark": "runtime error: Query timed out"}""")).getMessage.nn.contains("timed out"))
    assert(intercept[OsmException](ofJson("<html>")).getMessage.nn.contains("no JSON"))
  }
}
