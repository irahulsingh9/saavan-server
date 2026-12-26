package com.saavan.data.db

import com.saavan.data.model.PlayEvent
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.mockito.Mockito.*
import java.sql.{Connection, PreparedStatement, ResultSet, Timestamp}
import java.time.LocalDateTime

class PlayRepositoryTest {

  @Test
  def loadsPlaysFromDatabaseRows(): Unit = {
    val conn = mock(classOf[Connection])
    val ps = mock(classOf[PreparedStatement])
    val rs = mock(classOf[ResultSet])
    when(conn.prepareStatement(anyString())).thenReturn(ps)
    when(ps.executeQuery()).thenReturn(rs)
    when(rs.next()).thenReturn(true).thenReturn(false)
    when(rs.getString("phone")).thenReturn("+919000000001")
    when(rs.getLong("track_id")).thenReturn(1L)
    when(rs.getString("title")).thenReturn("Morning Raag")
    when(rs.getString("artist")).thenReturn("Saavan")
    when(rs.getTimestamp("played_at")).thenReturn(Timestamp.valueOf(LocalDateTime.of(2026, 1, 2, 10, 0)))
    when(rs.getInt("seconds_played")).thenReturn(30)

    val repo = new PlayRepository(() => conn)
    val events = repo.loadAll()

    assertEquals(1, events.size)
    assertEquals(
      PlayEvent("+919000000001", 1L, "Morning Raag", "Saavan", LocalDateTime.of(2026, 1, 2, 10, 0), 30),
      events.head
    )
    verify(ps).close()
    verify(conn).close()
  }

  @Test
  def emptyTableGivesEmptySeq(): Unit = {
    val conn = mock(classOf[Connection])
    val ps = mock(classOf[PreparedStatement])
    val rs = mock(classOf[ResultSet])
    when(conn.prepareStatement(anyString())).thenReturn(ps)
    when(ps.executeQuery()).thenReturn(rs)
    when(rs.next()).thenReturn(false)

    val repo = new PlayRepository(() => conn)
    val events = repo.loadAll()

    assertTrue(events.isEmpty)
    verify(ps).close()
    verify(conn).close()
  }
}
