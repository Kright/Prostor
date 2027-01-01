package me.kright.prostor.osm.source

import me.kright.prostor.osm.{*, given}

import me.kright.gametools.util.withLock

import java.io.{ByteArrayInputStream, IOException}
import java.net.{ConnectException, NoRouteToHostException, URI}
import java.net.http.HttpClient.Redirect
import java.net.http.{HttpClient, HttpConnectTimeoutException, HttpRequest, HttpResponse}
import java.nio.channels.UnresolvedAddressException
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path, StandardCopyOption, StandardOpenOption}
import java.time.format.{DateTimeFormatter, DateTimeParseException}
import java.time.{Duration, ZonedDateTime}
import java.util.concurrent.locks.ReentrantLock
import java.util.zip.GZIPInputStream
import scala.jdk.CollectionConverters.*
import scala.util.Using

/** The public servers that maps and heights come from. They are a gift of others: one question at a time to those of Overpass, a second between two, and after a refusal a minute.
 *
 * @param patience how long a large file may give nothing before it is asked for anew
 * @param overpass addresses, asked one after another
 * @param rest     when they are busy, before they are asked again
 * @param terrain  where the tiles of heights lie */
private[osm] final class MapServer(told: String => Unit, patience: Duration = Duration.ofMinutes(1), overpass: Vector[String] = MapServer.overpass, rest: Duration = Duration.ofMinutes(1), terrain: String = MapServer.terrain) extends AutoCloseable {
  private val client = HttpClient.newBuilder.nn.followRedirects(Redirect.NORMAL).nn.connectTimeout(Duration.ofSeconds(10)).nn.build.nn
  private var lastAskedNs = System.nanoTime() - MapServer.pauseNs
  private val tiles = new ReentrantLock
  private var refusalOfTiles: OsmException | Null = null

  /** the answer of Overpass to an [[OverpassQuestion]], as JSON packed by gzip, into a file
   *
   * @param what     a person is told that it is asked for
   * @param isSpare  who asks does without it: each server is asked once and has a minute */
  def fetch(question: String, file: Path, what: String, isSpare: Boolean = false): Unit = {
    val body = "data=" + java.net.URLEncoder.encode(question, UTF_8)
    val minutes = if (isSpare) 1 else 5
    val refusal = askAll(body, file, what, minutes)
    if (refusal != null && isSpare) throw new OsmException(s"the map servers are busy ($refusal)")
    if (refusal != null) {
      told(s"the map servers are busy ($refusal), the next try is in ${rest.toSeconds} s")
      Thread.sleep(rest.toMillis)
      val again = askAll(body, file, what, minutes)
      if (again != null) throw new OsmException(s"the map servers are busy ($again). Try again in some minutes: what has come is kept")
    }
  }

  /** One after another until the answer is in the file, then null; else what the last one says that could be reached. */
  private def askAll(body: String, file: Path, what: String, minutes: Int): String | Null = {
    var refusal: String | Null = null
    var missing: IOException | Null = null
    var isThere = false
    var i = 0
    while (i < overpass.length && !isThere) {
      val host = URI.create(overpass(i)).getHost.nn
      told(s"asking $host for $what")
      try {
        ask(overpass(i), body, file, minutes)
        isThere = true
      } catch {
        case e: IOException if MapServer.isUnreachable(e) => missing = e
        case e: (IOException | OsmException) => refusal = s"$host: ${e.getMessage}"
      }
      i += 1
    }
    if (isThere) return null
    if (refusal == null) throw new NoNetException(missing)
    refusal
  }

  private def ask(address: String, body: String, file: Path, minutes: Int): Unit = {
    val request = MapServer.request(address, minutes).header("Accept-Encoding", "gzip").nn
      .header("Content-Type", "application/x-www-form-urlencoded").nn.POST(HttpRequest.BodyPublishers.ofString(body)).nn.build.nn
    Thread.sleep(Math.max(0, (MapServer.pauseNs - (System.nanoTime() - lastAskedNs)) / 1_000_000))
    val answer = client.send(request, HttpResponse.BodyHandlers.ofByteArray()).nn
    lastAskedNs = System.nanoTime()
    if (answer.statusCode != 200) throw new OsmException(s"it answers ${answer.statusCode}")
    val content = if (answer.headers.nn.firstValue("Content-Encoding").nn.orElse("") == "gzip") answer.body.nn else MapServer.packed(answer.body.nn)
    // it may give up on the way and tell so at the end, with a good status
    OverpassJson.read(new GZIPInputStream(new ByteArrayInputStream(content)))
    MapServer.save(content, file)
  }

  /** Heights of a square of the world as a picture. Several threads ask, and the server gets one question at a time; after its first refusal none. */
  def fetchTile(zoom: Int, column: Int, row: Int, file: Path): Unit = tiles.withLock {
    val before = refusalOfTiles
    if (before != null) throw before
    Thread.sleep(MapServer.pauseOfTilesMs)
    val request = MapServer.request(s"$terrain/$zoom/$column/$row.png", minutes = 1).build.nn
    try {
      val answer = client.send(request, HttpResponse.BodyHandlers.ofByteArray()).nn
      if (answer.statusCode != 200) throw new OsmException(s"the server of heights answers ${answer.statusCode} to $zoom/$column/$row")
      MapServer.save(answer.body.nn, file)
    } catch {
      case e: OsmException =>
        refusalOfTiles = e
        throw e
      case e: IOException => throw MapServer.explained(s"no heights of $zoom/$column/$row: $e", e)
    }
  }

  def fetchList(address: String, file: Path): Unit = try {
    val answer = client.send(MapServer.request(address, minutes = 2).build, HttpResponse.BodyHandlers.ofByteArray()).nn
    if (answer.statusCode == 200) MapServer.save(answer.body.nn, file) else throw new OsmException(s"$address answers ${answer.statusCode}")
  } catch {
    case e: IOException => throw MapServer.explained(s"$address: $e", e)
  }

  /** A large file. After a break, or when nothing comes for [[patience]], it goes on from there, by itself and at the next start; a newer one at the server is begun anew.
   * One that is there already stays until all of a newer one has come, and for good if the server has none. */
  def fetchLarge(address: String, file: Path): Unit = {
    try {
      Files.createDirectories(file.getParent)
      val head = client.send(MapServer.request(address, minutes = 1).method("HEAD", HttpRequest.BodyPublishers.noBody).nn.build, HttpResponse.BodyHandlers.discarding()).nn
      if (head.statusCode != 200) throw new OsmException(s"$address answers ${head.statusCode}")
      val size = head.headers.nn.firstValueAsLong("Content-Length").nn.orElse(-1)
      if (size <= 0) throw new OsmException(s"$address does not tell its size")
      if (Files.exists(file) && !MapServer.isNewer(head, file)) {
        told(s"${URI.create(address).getHost} has no newer ${file.getFileName}")
        return
      }
      val free = Files.getFileStore(file.getParent).nn.getUsableSpace
      if (free < size * 2) throw new OsmException(s"$address is ${size >> 20} MB, and of the disk with ${file.getParent} ${free >> 20} MB are free")
      told(s"${file.getFileName}, ${size >> 20} MB, from ${URI.create(address).getHost}")

      val stamp = Integer.toHexString(head.headers.nn.firstValue("Last-Modified").nn.orElse("").nn.hashCode)
      val part = file.resolveSibling(s"${file.getFileName}.$size.$stamp.part").nn
      // of an older file at the server
      Using.resource(Files.newDirectoryStream(file.getParent, s"${file.getFileName}.*.part").nn)(_.asScala.filterNot(_.equals(part)).foreach(Files.delete))
      if (!Files.exists(part)) Files.createFile(part)

      var breaks = 0
      while (Files.size(part) < size) {
        val had = Files.size(part)
        // the address the first one led to, so that the pieces are of one file
        try fetchRest(head.uri.toString, part, size) catch {
          case e: IOException =>
            breaks = if (Files.size(part) > had) 0 else breaks + 1
            if (breaks == 5) throw e
            told(s"${file.getFileName}: a break at ${Files.size(part) * 100 / size} %, it goes on")
            Thread.sleep(Math.min(patience.toMillis, 5000))
        }
      }
      if (Files.size(part) != size) {
        Files.delete(part)
        throw new OsmException(s"$address gave more than its $size bytes; start again")
      }
      Files.move(part, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    } catch {
      case e: IOException => throw MapServer.explained(s"$address: $e; start again, and it goes on from there", e)
    }
  }

  private def fetchRest(address: String, part: Path, size: Long): Unit = {
    val had = Files.size(part)
    val request = MapServer.request(address, minutes = 24 * 60)
    if (had > 0) request.header("Range", s"bytes=$had-")
    val answer = client.send(request.build, HttpResponse.BodyHandlers.ofInputStream()).nn
    if (answer.statusCode != 200 && answer.statusCode != 206) throw new IOException(s"it answers ${answer.statusCode}")
    val isGoingOn = answer.statusCode == 206
    Using.resources(answer.body.nn, Files.newOutputStream(part, StandardOpenOption.WRITE, if (isGoingOn) StandardOpenOption.APPEND else StandardOpenOption.TRUNCATE_EXISTING).nn, new Watch(patience)) { (from, to, watch) =>
      watch.begin(from)
      val buffer = new Array[Byte](1 << 18)
      var done = if (isGoingOn) had else 0L
      var read = from.read(buffer)
      while (read >= 0) {
        watch.isAlive()
        to.write(buffer, 0, read)
        if ((done + read) * 10 / size > done * 10 / size) told(s"${part.getFileName.toString.split(".osm").nn(0)}: ${(done + read) * 100 / size} %")
        done += read
        read = from.read(buffer)
      }
      if (done < size) throw new IOException(s"$done of $size bytes came")
    }
  }

  override def close(): Unit = client.close()
}


/** Closes a stream that gives nothing for too long: a read of it knows no limit of its own. */
private final class Watch(patience: Duration) extends AutoCloseable {
  @volatile private var lastNs = System.nanoTime()
  private var thread: Thread | Null = null

  def begin(stream: java.io.InputStream): Unit = thread = Thread.startVirtualThread { () =>
    try {
      while (System.nanoTime() - lastNs < patience.toNanos) Thread.sleep(Math.max(1, patience.toMillis / 10))
      stream.close()
    } catch {
      case _: (InterruptedException | IOException) =>
    }
  }

  def isAlive(): Unit = lastNs = System.nanoTime()

  override def close(): Unit = {
    val running = thread
    if (running != null) running.interrupt()
  }
}


private object MapServer {
  private val agent = "prostor-osm/0.1"
  private val pauseNs = 1_000_000_000L
  private val pauseOfTilesMs = 100L
  // the first two are the machines behind overpass-api.de, of which one may be off
  private val overpass = Vector("https://z.overpass-api.de/api/interpreter", "https://lz4.overpass-api.de/api/interpreter", "https://overpass.private.coffee/api/interpreter")
  private val terrain = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium"

  /** No question has come to the server. A client wraps the reason, once or more. */
  private def isUnreachable(e: IOException): Boolean = Iterator.iterate[Throwable | Null](e)(_.nn.getCause).takeWhile(_ != null).exists {
    case _: (UnresolvedAddressException | ConnectException | NoRouteToHostException | HttpConnectTimeoutException) => true
    case _ => false
  }

  /** true if it does not tell */
  private def isNewer(answer: HttpResponse[?], file: Path): Boolean = {
    val told = answer.headers.nn.firstValue("Last-Modified").nn.orElse("").nn
    try !ZonedDateTime.parse(told, DateTimeFormatter.RFC_1123_DATE_TIME).nn.toInstant.nn.isBefore(Files.getLastModifiedTime(file).toInstant) catch {
      case _: DateTimeParseException => true
    }
  }

  private def explained(message: String, e: IOException): OsmException = if (isUnreachable(e)) new NoNetException(e) else new OsmException(message, e)

  /** @param minutes until the answer begins, and by a later JDK until its end */
  def request(address: String, minutes: Int): HttpRequest.Builder =
    HttpRequest.newBuilder(URI.create(address)).nn.timeout(Duration.ofMinutes(minutes)).nn.header("User-Agent", agent).nn

  def packed(content: Array[Byte]): Array[Byte] = {
    val bytes = new java.io.ByteArrayOutputStream(content.length / 4)
    val gzip = new java.util.zip.GZIPOutputStream(bytes)
    gzip.write(content)
    gzip.close()
    bytes.toByteArray.nn
  }

  /** the file is whole or it is not there */
  def save(content: Array[Byte], file: Path): Unit = WholeFile.write(file)(Files.write(_, content))
}
