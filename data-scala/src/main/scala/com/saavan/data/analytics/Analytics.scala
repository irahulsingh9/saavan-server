package com.saavan.data.analytics

import com.saavan.data.model.*

object Analytics {

  val DefaultTopLimit: Int = 10

  def build(events: Seq[PlayEvent], topLimit: Int = DefaultTopLimit): AnalyticsReport = {
    val totalPlays = events.size
    val totalSeconds = events.map(_.secondsPlayed.toLong).sum
    val uniqueListeners = events.map(_.phone).distinct.size

    val topTracks = events
      .groupBy(e => (e.trackId, e.title, e.artist))
      .toSeq
      .map { case ((trackId, title, artist), plays) =>
        TrackStat(trackId, title, artist, plays.size, plays.map(_.secondsPlayed.toLong).sum)
      }
      .sortBy(t => (-t.plays, -t.totalSeconds, t.title))
      .take(topLimit)

    val topArtists = events
      .groupBy(_.artist)
      .toSeq
      .map { case (artist, plays) =>
        ArtistStat(artist, plays.size, plays.map(_.secondsPlayed.toLong).sum)
      }
      .sortBy(a => (-a.plays, a.artist))
      .take(topLimit)

    val dailyPlays = events
      .groupBy(_.playedAt.toLocalDate)
      .toSeq
      .map { case (day, plays) =>
        DailyStat(day, plays.size, plays.map(_.secondsPlayed.toLong).sum)
      }
      .sortBy(_.day)

    AnalyticsReport(totalPlays, totalSeconds, uniqueListeners, topTracks, topArtists, dailyPlays)
  }
}
