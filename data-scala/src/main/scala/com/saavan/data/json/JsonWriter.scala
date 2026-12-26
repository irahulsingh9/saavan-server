package com.saavan.data.json

import com.saavan.data.model.*

object JsonWriter {

  def escape(s: String): String = {
    val sb = new StringBuilder
    s.foreach {
      case '"'  => sb.append("\\\"")
      case '\\' => sb.append("\\\\")
      case '\n' => sb.append("\\n")
      case '\r' => sb.append("\\r")
      case '\t' => sb.append("\\t")
      case c if c < ' ' => sb.append(f"\\u${c.toInt}%04x")
      case c => sb.append(c)
    }
    sb.toString
  }

  private def str(s: String): String = "\"" + escape(s) + "\""

  def report(r: AnalyticsReport): String = {
    val topTracks = r.topTracks
      .map(t =>
        s"""{"trackId":${t.trackId},"title":${str(t.title)},"artist":${str(t.artist)},"plays":${t.plays},"totalSeconds":${t.totalSeconds}}"""
      )
      .mkString("[", ",", "]")

    val topArtists = r.topArtists
      .map(a =>
        s"""{"artist":${str(a.artist)},"plays":${a.plays},"totalSeconds":${a.totalSeconds}}"""
      )
      .mkString("[", ",", "]")

    val dailyPlays = r.dailyPlays
      .map(d =>
        s"""{"day":${str(d.day.toString)},"plays":${d.plays},"totalSeconds":${d.totalSeconds}}"""
      )
      .mkString("[", ",", "]")

    s"""{"totalPlays":${r.totalPlays},"totalSeconds":${r.totalSeconds},"uniqueListeners":${r.uniqueListeners},"topTracks":$topTracks,"topArtists":$topArtists,"dailyPlays":$dailyPlays}"""
  }
}
