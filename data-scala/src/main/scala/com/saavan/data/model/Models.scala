package com.saavan.data.model

import java.time.{LocalDate, LocalDateTime}

final case class PlayEvent(
    phone: String,
    trackId: Long,
    title: String,
    artist: String,
    playedAt: LocalDateTime,
    secondsPlayed: Int
)

final case class TrackStat(
    trackId: Long,
    title: String,
    artist: String,
    plays: Int,
    totalSeconds: Long
)

final case class ArtistStat(
    artist: String,
    plays: Int,
    totalSeconds: Long
)

final case class DailyStat(
    day: LocalDate,
    plays: Int,
    totalSeconds: Long
)

final case class AnalyticsReport(
    totalPlays: Int,
    totalSeconds: Long,
    uniqueListeners: Int,
    topTracks: Seq[TrackStat],
    topArtists: Seq[ArtistStat],
    dailyPlays: Seq[DailyStat]
)
