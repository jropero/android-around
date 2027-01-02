package uk.co.ekult.around

import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.zip.GZIPOutputStream

/** Takes what is measured, in the format of a [RawLog]. */
interface Lines {
    fun line(vararg parts: Any?)
}

/**
 * Everything received during a scan, each time it was received, for a later analysis. One line each, parts separated by tabs,
 * times in ms since the start (below 0: measured a little before it). What repeats (devices, adverts, access points) is written once with a number.
 *
 *     A  number  address  kind  paired  name          a device
 *     D  number  hex                                  what an advert says
 *     b  time  device  advert  dBm  power  phy  second phy  set  interval  connectable
 *     W  number  bssid  ssid  frequency  width  centre 0  centre 1  standard  measures distance  protection  id/ext/hex …
 *     w  time  access point  dBm
 *     l  time  bssid  hex                            how busy an access point is (devices, channel)
 *     o  time  bssid  ssid  dBm  frequency  protection  the access point this phone is connected to
 *     c  time  a mobile network cell, as Android describes it
 *     n  time  network  sign of 5G  dBm of 5G  dB above noise of 5G  widths of the channels, kHz  data flowed lately   mobile data: at each change, and every 10 s ([Mobile])
 *     x  time  screen  battery  charging  network  location  bluetooth  wifi   the state of the phone (1 or 0, %)
 *     g  time  latitude  longitude  accuracy  altitude  speed  bearing
 *     p  time  latitude  longitude  accuracy        instead of g: the phone rests since this position (no GPS used)
 *     s  time  system:satellite:strength:height:direction:used …
 *     m  time  x  y  z                                magnetic field, µT
 *     r  time  x  y  z  w                             how the phone is turned
 *     a  time  x  y  z                                acceleration, m/s² (every 200 ms)
 *     y  time  x  y  z                                turn rate, rad/s (every 200 ms)
 *     i  time  lux                                    light
 */
class RawLog(file: File, startedAt: Long) : Lines {
    private val thread = Executors.newSingleThreadExecutor()
    private val out = GZIPOutputStream(FileOutputStream(file), 16_384, true)
    private val numbers = HashMap<String, Int>()

    init {
        line("# around 1\tstarted $startedAt")
    }

    /** On its own thread; a full disk must not stop the scan. */
    private fun write(work: () -> Unit) {
        if (!thread.isShutdown) thread.execute { runCatching(work) }
    }

    private fun put(text: String) {
        out.write(text.toByteArray())
        out.write('\n'.code)
    }

    override fun line(vararg parts: Any?) = write { put(parts.joinToString("\t") { clean(it) }) }

    /** [what] is written before, the first time. */
    private fun number(kind: Char, what: String): Int = numbers.getOrPut("$kind$what") {
        (numbers.size + 1).also { put("$kind\t$it\t$what") }
    }

    fun packet(time: Long, device: List<Any?>, advert: ByteArray, vararg rest: Any?) = write {
        val who = number('A', device.joinToString("\t", transform = ::clean))
        val what = number('D', advert.hex())
        put("b\t$time\t$who\t$what\t" + rest.joinToString("\t", transform = ::clean))
    }

    private val seen = HashSet<String>()

    /** Android gives the same list several times: once per moment is enough. */
    fun point(time: Long, bssid: String, level: Int, about: List<Any?>) = write {
        if (seen.add("$bssid $time")) put("w\t$time\t${number('W', "$bssid\t" + about.joinToString("\t", transform = ::clean))}\t$level")
    }

    fun flush() = write { out.flush() }

    fun close() {
        write { out.close() }
        thread.shutdown()
        runCatching { thread.awaitTermination(2, java.util.concurrent.TimeUnit.SECONDS) }
    }

    private fun clean(part: Any?) = part?.toString()?.replace('\t', ' ')?.replace('\n', ' ')?.replace('\r', ' ').orEmpty()
}
