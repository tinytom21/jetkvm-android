package io.github.tinytom21.jetpad.jetkvm

import org.webrtc.RTCStatsReport

/**
 * Turns WebRTC's stats into short log lines for the debug log: which network path the link
 * uses (without the addresses themselves) and how healthy it is.
 */
object LinkStats {

    /** What kind of address this is, so the log says the path without giving the address. */
    fun addressKind(address: String?): String {
        if (address.isNullOrEmpty()) return "?"
        if (address.contains(':')) {
            val a = address.lowercase()
            return when {
                a.startsWith("fd7a:115c:a1e0") -> "tailscale-v6"
                a.startsWith("fe80") -> "link-local-v6"
                a.startsWith("fc") || a.startsWith("fd") -> "private-v6"
                else -> "public-v6"
            }
        }
        val parts = address.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size != 4) return if (address.endsWith(".local")) "mdns" else "name"
        val (a, b) = parts[0] to parts[1]
        return when {
            a == 100 && b in 64..127 -> "tailscale"
            a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168) -> "lan"
            a == 127 -> "loopback"
            a == 169 && b == 254 -> "link-local"
            else -> "public"
        }
    }

    /** The path the link uses now, e.g. "host/udp tailscale -> host/udp tailscale", or null. */
    fun path(report: RTCStatsReport): String? {
        val stats = report.statsMap
        val pair = selectedPair(report) ?: return null
        val local = stats[pair.members["localCandidateId"] as? String]?.members ?: return null
        val remote = stats[pair.members["remoteCandidateId"] as? String]?.members ?: return null
        fun side(m: Map<String, Any>): String {
            val type = m["candidateType"] ?: "?"
            val protocol = m["protocol"] ?: "?"
            val kind = addressKind((m["address"] ?: m["ip"]) as? String)
            val relay = m["relayProtocol"]?.let { " via $it relay" } ?: ""
            val net = m["networkType"]?.let { " ($it)" } ?: ""
            return "$type/$protocol $kind$relay$net"
        }
        return "${side(local)} -> ${side(remote)}"
    }

    /** The video codec, picture size and decoder, e.g. "video/H265 1920x1080, decoder c2.qti.hevc.decoder". */
    fun video(report: RTCStatsReport): String? {
        val stats = report.statsMap
        val v = stats.values.firstOrNull { it.type == "inbound-rtp" && it.members["kind"] == "video" }?.members
            ?: return null
        val codec = (v["codecId"] as? String)?.let { stats[it]?.members?.get("mimeType") } ?: "?"
        val w = v["frameWidth"]
        val h = v["frameHeight"]
        val size = if (w != null && h != null) " ${w}x$h" else ""
        val decoder = v["decoderImplementation"]?.let { ", decoder $it" } ?: ""
        val efficient = when (v["powerEfficientDecoder"]) {
            true -> " (hardware)"
            false -> " (software)"
            else -> ""
        }
        return "$codec$size$decoder$efficient"
    }

    /** The video codecs an SDP offers, in order, e.g. "VP8, VP9, H264, H265, AV1". */
    fun offeredVideoCodecs(sdp: String): String {
        val video = sdp.split("\nm=").firstOrNull { it.startsWith("video") || it.startsWith("m=video") } ?: return "?"
        return Regex("a=rtpmap:\\d+ ([A-Za-z0-9]+)/").findAll(video).map { it.groupValues[1] }
            .filter { it !in setOf("rtx", "red", "ulpfec", "flexfec-03") }.distinct().joinToString(", ")
    }

    /** Running totals that [health] compares against to give rates. */
    data class Totals(val atUs: Double = 0.0, val bytesIn: Long = 0, val frames: Long = 0)

    /** One line of link health, and the totals to pass next time. */
    fun health(report: RTCStatsReport, before: Totals): Pair<String, Totals> {
        val pair = selectedPair(report)?.members
        val rtt = (pair?.get("currentRoundTripTime") as? Double)?.let { "${(it * 1000).toInt()} ms" } ?: "?"
        val bytesIn = (pair?.get("bytesReceived") as? java.math.BigInteger)?.toLong()
            ?: (pair?.get("bytesReceived") as? Number)?.toLong() ?: 0L
        val video = report.statsMap.values.firstOrNull {
            it.type == "inbound-rtp" && it.members["kind"] == "video"
        }?.members
        val frames = (video?.get("framesDecoded") as? Number)?.toLong() ?: 0L
        val lost = (video?.get("packetsLost") as? Number)?.toLong()
        val now = report.timestampUs
        val seconds = if (before.atUs > 0) (now - before.atUs) / 1_000_000.0 else 0.0
        val rate = if (seconds > 0) "${((bytesIn - before.bytesIn) / seconds / 1024).toInt()} kB/s" else "?"
        val fps = if (seconds > 0) "%.0f".format((frames - before.frames) / seconds) else "?"
        val line = "rtt $rtt, in $rate, video $fps fps" + (lost?.let { ", lost $it packets" } ?: "")
        return line to Totals(now, bytesIn, frames)
    }

    private fun selectedPair(report: RTCStatsReport) = report.statsMap.let { stats ->
        val transport = stats.values.firstOrNull { it.type == "transport" }
        (transport?.members?.get("selectedCandidatePairId") as? String)?.let { stats[it] }
            ?: stats.values.firstOrNull {
                it.type == "candidate-pair" && it.members["nominated"] == true && it.members["state"] == "succeeded"
            }
    }
}
