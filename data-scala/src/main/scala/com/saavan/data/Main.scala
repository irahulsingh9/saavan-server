package com.saavan.data

import com.saavan.data.analytics.Analytics
import com.saavan.data.db.PlayRepository
import com.saavan.data.json.JsonWriter

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

object Main {

  def main(args: Array[String]): Unit = {
    val outPath = parseOut(args)
    val events = new PlayRepository().loadAll()
    val report = Analytics.build(events)
    val json = JsonWriter.report(report)

    outPath match {
      case Some(p) =>
        Option(p.getParent).foreach { dir =>
          val _ = Files.createDirectories(dir)
        }
        val _ = Files.writeString(p, json + "\n", StandardCharsets.UTF_8)
        println(s"Report written to ${p.toAbsolutePath} (${events.size} plays)")
      case None =>
        println(json)
    }
  }

  private def parseOut(args: Array[String]): Option[Path] = {
    val idx = args.indexOf("--out")
    if (idx >= 0 && idx + 1 < args.length) Some(Path.of(args(idx + 1))) else None
  }
}
