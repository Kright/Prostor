package me.kright.prostor.osm

import com.sun.net.httpserver.HttpServer
import me.kright.prostor.osm.source.{MapServer, NoNetException}
import org.scalatest.funsuite.AnyFunSuite

import java.net.{InetAddress, InetSocketAddress, ServerSocket}
import java.nio.file.Files
import java.nio.file.attribute.FileTime
import java.time.{Duration, Instant}
import scala.util.Using

class MapServerSuite extends AnyFunSuite {
  private val unknown = "http://nowhere.invalid/api"
  private lazy val refusing = s"http://127.0.0.1:${Using.resource(new ServerSocket(0))(_.getLocalPort)}/api"

  /** @return whether the answer is in its file */
  private def fetch(servers: Vector[String], rest: Duration = Duration.ofMinutes(10)): Boolean = {
    val folder = Files.createTempDirectory("maps").nn
    val file = folder.resolve("map.json.gz").nn
    try Using.resource(new MapServer(_ => (), overpass = servers, rest = rest)) { server =>
      server.fetch("a question", file, what = "a map")
      Files.exists(file)
    } finally {
      Files.deleteIfExists(file)
      Files.delete(folder)
    }
  }

  /** @param statuses of its answers in their order, the last one for all after it
   *  @param use      gets its address and how often it was asked */
  private def withServer(statuses: Int*)(use: (String, () => Int) => Unit): Unit = {
    @volatile var asked = 0
    val http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress, 0), 0).nn
    http.createContext("/", exchange => {
      val body = """{"elements": []}""".getBytes("UTF-8").nn
      val status = statuses(Math.min(asked, statuses.length - 1))
      asked += 1
      exchange.sendResponseHeaders(status, body.length)
      exchange.getResponseBody.nn.write(body)
      exchange.close()
    })
    http.start()
    try use(s"http://127.0.0.1:${http.getAddress.getPort}/api", () => asked) finally http.stop(0)
  }

  test("without a net, or where no server can be reached, it is said at once and in words") {
    for (servers <- Seq(Vector(unknown, unknown), Vector(refusing, refusing), Vector(unknown, refusing))) {
      val begun = System.nanoTime
      val refusal = intercept[NoNetException](fetch(servers))
      assert(refusal.getMessage.nn.contains("Is there a network?") && System.nanoTime - begun < 20e9)
    }
  }

  test("a large file from a server that is not there is refused in the same words") {
    val file = Files.createTempDirectory("extracts").nn.resolve("town.osm.pbf")
    try intercept[NoNetException](Using.resource(new MapServer(_ => ()))(_.fetchLarge(unknown, file))) finally Files.delete(file.getParent)
  }

  test("a server that cannot be reached is passed over for the next one") {
    withServer(200)((address, asked) => assert(fetch(Vector(unknown, refusing, address)) && asked() == 1))
  }

  test("a busy server is asked once more after a rest, though the others cannot be reached") {
    withServer(429, 200)((address, asked) => assert(fetch(Vector(address, unknown), rest = Duration.ofMillis(10)) && asked() == 2))
  }

  test("a server that stays busy is left alone, and its answer is told") {
    withServer(429) { (address, asked) =>
      val refusal = intercept[OsmException](fetch(Vector(address), rest = Duration.ofMillis(10)))
      assert(!refusal.isInstanceOf[NoNetException] && refusal.getMessage.nn.contains("429") && refusal.getMessage.nn.contains("minutes") && asked() == 2)
    }
  }

  test("a large file is loaded anew only if the server has a newer one") {
    val body = Array.fill[Byte](1000)(7)
    @volatile var changed = "Mon, 01 Dec 2025 10:00:00 GMT"
    @volatile var loads = 0
    val http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress, 0), 0).nn
    http.createContext("/", exchange => {
      exchange.getResponseHeaders.nn.set("Last-Modified", changed)
      if (exchange.getRequestMethod == "HEAD") {
        exchange.getResponseHeaders.nn.set("Content-Length", body.length.toString)
        exchange.sendResponseHeaders(200, -1)
      } else {
        loads += 1
        exchange.sendResponseHeaders(200, body.length)
        exchange.getResponseBody.nn.write(body)
      }
      exchange.close()
    })
    http.start()
    val file = Files.createTempDirectory("extracts").nn.resolve("town.osm.pbf").nn
    try Using.resource(new MapServer(_ => ())) { server =>
      Files.writeString(file, "of yesterday")
      Files.setLastModifiedTime(file, FileTime.from(Instant.parse("2025-12-02T10:00:00Z")))
      server.fetchLarge(s"http://127.0.0.1:${http.getAddress.getPort}/town", file)
      assert(loads == 0 && Files.readString(file) == "of yesterday")
      changed = "Wed, 03 Dec 2025 10:00:00 GMT"
      server.fetchLarge(s"http://127.0.0.1:${http.getAddress.getPort}/town", file)
      assert(loads == 1 && Files.size(file) == body.length)
    } finally {
      http.stop(0)
      Files.delete(file)
      Files.delete(file.getParent)
    }
  }
}
