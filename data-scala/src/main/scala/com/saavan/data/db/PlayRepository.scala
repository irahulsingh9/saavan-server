package com.saavan.data.db

import com.saavan.data.model.PlayEvent

import java.sql.{Connection, DriverManager, SQLException}
import scala.collection.mutable.ArrayBuffer

class PlayRepository(connectionOpener: () => Connection) {

  def this() = this(() => PlayRepository.openConnection())

  def loadAll(): Seq[PlayEvent] = {
    val sql =
      """SELECT h.phone, h.track_id, t.title, t.artist, h.played_at, h.seconds_played
        |FROM listening_history h
        |JOIN tracks t ON t.id = h.track_id
        |ORDER BY h.played_at, h.id""".stripMargin

    val c = connectionOpener()
    try {
      val ps = c.prepareStatement(sql)
      try {
        val rs = ps.executeQuery()
        val buf = ArrayBuffer.empty[PlayEvent]
        while (rs.next()) {
          buf += PlayEvent(
            phone = rs.getString("phone"),
            trackId = rs.getLong("track_id"),
            title = rs.getString("title"),
            artist = rs.getString("artist"),
            playedAt = rs.getTimestamp("played_at").toLocalDateTime,
            secondsPlayed = rs.getInt("seconds_played")
          )
        }
        buf.toSeq
      } finally {
        ps.close()
      }
    } finally {
      c.close()
    }
  }
}

object PlayRepository {

  private def jdbcUrl: String = sys.env.getOrElse("SAAVAN_DB_URL", "jdbc:postgresql://127.0.0.1:5432/saavan")
  private def user: String = sys.env.getOrElse("SAAVAN_DB_USER", "postgres")
  private def pass: String = sys.env.getOrElse("SAAVAN_DB_PASSWORD", "saavanpass")

  def openConnection(): Connection = {
    try Class.forName("org.postgresql.Driver")
    catch { case e: ClassNotFoundException => throw new SQLException("postgres driver not found", e) }

    var last: SQLException = null
    var i = 1
    while (i <= 5) {
      try {
        DriverManager.setLoginTimeout(5)
        return DriverManager.getConnection(jdbcUrl, user, pass)
      } catch {
        case e: SQLException =>
          last = e
          try Thread.sleep(200L * i)
          catch { case _: InterruptedException => Thread.currentThread().interrupt() }
      }
      i += 1
    }
    throw last
  }
}
