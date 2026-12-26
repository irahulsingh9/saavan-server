package com.saavan.data.analytics

import com.saavan.data.json.JsonWriter
import com.saavan.data.model.PlayEvent
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

import java.time.LocalDateTime

class AnalyticsTest {

  private def play(
      phone: String,
      trackId: Long,
      title: String,
      artist: String,
      day: Int,
      seconds: Int
  ): PlayEvent =
    PlayEvent(phone, trackId, title, artist, LocalDateTime.of(2026, 1, day, 10, 0), seconds)

  private def sampleEvents: Seq[PlayEvent] = Seq(
    play("+911", 1L, "Morning Raag", "Saavan", 1, 30),
    play("+911", 1L, "Morning Raag", "Saavan", 1, 30),
    play("+912", 2L, "Evening Wave", "Other", 1, 20),
    play("+912", 1L, "Morning Raag", "Saavan", 2, 30),
    play("+911", 2L, "Evening Wave", "Other", 2, 10)
  )

  @Test
  def emptyHistoryGivesZeroReport(): Unit = {
    val r = Analytics.build(Seq.empty)

    assertEquals(0, r.totalPlays)
    assertEquals(0L, r.totalSeconds)
    assertEquals(0, r.uniqueListeners)
    assertTrue(r.topTracks.isEmpty)
    assertTrue(r.topArtists.isEmpty)
    assertTrue(r.dailyPlays.isEmpty)
  }

  @Test
  def computesTotalsAndUniqueListeners(): Unit = {
    val r = Analytics.build(sampleEvents)

    assertEquals(5, r.totalPlays)
    assertEquals(120L, r.totalSeconds)
    assertEquals(2, r.uniqueListeners)
  }

  @Test
  def ranksTopTracksByPlaysThenSeconds(): Unit = {
    val r = Analytics.build(sampleEvents)

    assertEquals(2, r.topTracks.size)
    val top = r.topTracks.head
    assertEquals(1L, top.trackId)
    assertEquals("Morning Raag", top.title)
    assertEquals(3, top.plays)
    assertEquals(90L, top.totalSeconds)
    assertEquals(2, r.topTracks(1).plays)
  }

  @Test
  def topLimitCapsLists(): Unit = {
    val r = Analytics.build(sampleEvents, topLimit = 1)

    assertEquals(1, r.topTracks.size)
    assertEquals(1, r.topArtists.size)
    assertEquals(2, r.dailyPlays.size)
  }

  @Test
  def ranksTopArtistsByPlays(): Unit = {
    val r = Analytics.build(sampleEvents)

    assertEquals(2, r.topArtists.size)
    assertEquals("Saavan", r.topArtists.head.artist)
    assertEquals(3, r.topArtists.head.plays)
    assertEquals(90L, r.topArtists.head.totalSeconds)
    assertEquals("Other", r.topArtists(1).artist)
  }

  @Test
  def groupsPlaysPerDayInDateOrder(): Unit = {
    val r = Analytics.build(sampleEvents)

    assertEquals(2, r.dailyPlays.size)
    assertEquals(1, r.dailyPlays.head.day.getDayOfMonth)
    assertEquals(3, r.dailyPlays.head.plays)
    assertEquals(80L, r.dailyPlays.head.totalSeconds)
    assertEquals(2, r.dailyPlays(1).day.getDayOfMonth)
    assertEquals(2, r.dailyPlays(1).plays)
    assertEquals(40L, r.dailyPlays(1).totalSeconds)
  }

  @Test
  def jsonWriterProducesReportJson(): Unit = {
    val json = JsonWriter.report(Analytics.build(sampleEvents))

    assertTrue(json.startsWith("{\"totalPlays\":5,\"totalSeconds\":120,\"uniqueListeners\":2"), json)
    assertTrue(json.contains("\"topTracks\":[{\"trackId\":1,\"title\":\"Morning Raag\""), json)
    assertTrue(json.contains("\"dailyPlays\":[{\"day\":\"2026-01-01\",\"plays\":3,\"totalSeconds\":80}"), json)
    assertTrue(json.endsWith("]}"), json)
  }

  @Test
  def emptyReportJsonHasEmptyLists(): Unit = {
    val json = JsonWriter.report(Analytics.build(Seq.empty))

    val expected =
      """{"totalPlays":0,"totalSeconds":0,"uniqueListeners":0,"topTracks":[],"topArtists":[],"dailyPlays":[]}"""
    assertEquals(expected, json)
  }

  @Test
  def jsonWriterEscapesSpecialCharacters(): Unit = {
    val r = Analytics.build(Seq(play("+911", 1L, "A \"quoted\" \\ song", "Art\nX", 1, 30)))
    val json = JsonWriter.report(r)

    assertTrue(json.contains("\"title\":\"A \\\"quoted\\\" \\\\ song\""), json)
    assertTrue(json.contains("\"artist\":\"Art\\nX\""), json)
  }
}
