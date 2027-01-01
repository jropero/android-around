package uk.co.ekult.around

import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.serialization.Serializable

/** One moment of the phone while a scan ran, from the x line of a raw log. */
data class PhoneState(
    val screen: Boolean, val battery: Int, val charging: Boolean, val network: String,
    val location: Boolean, val bluetooth: Boolean, val wifi: Boolean,
)

/** The access point this phone was connected to, from the o line of a raw log. */
data class OwnLink(val bssid: String, val ssid: String, val level: Int, val frequency: Int, val capabilities: String) {
    val band get() = when (frequency) {
        in 2400..2500 -> "2.4 GHz"
        in 4900..5924 -> "5 GHz"
        in 5925..7125 -> "6 GHz"
        else -> "other"
    }
}

fun stateOfLine(line: String): PhoneState? {
    val p = line.split('\t')
    if (p.size < 9 || p[0] != "x") return null
    val battery = p[3].toIntOrNull() ?: return null
    return PhoneState(p[2] == "1", battery, p[4] == "1", p[5], p[6] == "1", p[7] == "1", p[8] == "1")
}

fun ownLinkOfLine(line: String): OwnLink? {
    val p = line.split('\t')
    if (p.size < 7 || p[0] != "o") return null
    val level = p[4].toIntOrNull() ?: return null
    val frequency = p[5].toIntOrNull() ?: return null
    return OwnLink(p[2], p[3], level, frequency, p[6])
}

/** What the scans of a day or of a recording add up to, kept for good after the raw logs are deleted. No names, no addresses. */
@Serializable
data class Ledger(
    val scans: Int = 0,
    val states: Int = 0, val screensOn: Int = 0, val charging: Int = 0, val batterySum: Int = 0,
    val networks: Map<String, Int> = emptyMap(), val locationOff: Int = 0, val bluetoothOff: Int = 0, val wifiOff: Int = 0,
    val own: Int = 0, val ownBands: Map<String, Int> = emptyMap(),
    val lightSum: Double = 0.0, val lightSamples: Int = 0, val lightMax: Float = 0f,
    val accelSamples: Int = 0, val movingScans: Int = 0,
    val gyroSamples: Int = 0, val turningScans: Int = 0,
) {
    operator fun plus(o: Ledger) = Ledger(
        scans + o.scans, states + o.states, screensOn + o.screensOn, charging + o.charging, batterySum + o.batterySum,
        merged(networks, o.networks), locationOff + o.locationOff, bluetoothOff + o.bluetoothOff, wifiOff + o.wifiOff,
        own + o.own, merged(ownBands, o.ownBands), lightSum + o.lightSum, lightSamples + o.lightSamples,
        maxOf(lightMax, o.lightMax), accelSamples + o.accelSamples, movingScans + o.movingScans,
        gyroSamples + o.gyroSamples, turningScans + o.turningScans,
    )

    val batteryAvg: Double get() = if (states > 0) batterySum.toDouble() / states else -1.0
    val lightAvg: Double get() = if (lightSamples > 0) lightSum / lightSamples else -1.0

    private companion object {
        fun merged(a: Map<String, Int>, b: Map<String, Int>) = (a.keys + b.keys).associateWith { (a[it] ?: 0) + (b[it] ?: 0) }
    }
}

/** Reads the phone state, the own connection and the sensors of one raw log. Pure Kotlin. */
fun ledgerOf(lines: Sequence<String>): Ledger {
    var state: PhoneState? = null
    var own: OwnLink? = null
    var accel = 0
    var moving = false
    var gyro = 0
    var turning = false
    var lightSum = 0.0
    var lightN = 0
    var lightMax = 0f
    for (line in lines) {
        if (line.isEmpty()) continue
        when (line[0]) {
            'x' -> if (state == null) state = stateOfLine(line)
            'o' -> if (own == null) own = ownLinkOfLine(line)
            'a' -> {
                val p = line.split('\t')
                if (p.size < 5) continue
                val x = p[2].toFloatOrNull() ?: continue
                val y = p[3].toFloatOrNull() ?: continue
                val z = p[4].toFloatOrNull() ?: continue
                accel++
                if (abs(sqrt(x * x + y * y + z * z) - 9.81f) > 2.0f) moving = true
            }
            'y' -> {
                val p = line.split('\t')
                if (p.size < 5) continue
                val x = p[2].toFloatOrNull() ?: continue
                val y = p[3].toFloatOrNull() ?: continue
                val z = p[4].toFloatOrNull() ?: continue
                gyro++
                if (sqrt(x * x + y * y + z * z) > 1.0f) turning = true
            }
            'i' -> {
                val p = line.split('\t')
                if (p.size < 3) continue
                val lux = p[2].toFloatOrNull() ?: continue
                if (lux < 0f) continue
                lightSum += lux
                lightN++
                if (lux > lightMax) lightMax = lux
            }
        }
    }
    var ledger = Ledger(
        scans = 1, accelSamples = accel, gyroSamples = gyro, movingScans = if (moving) 1 else 0,
        turningScans = if (turning) 1 else 0, lightSum = lightSum, lightSamples = lightN, lightMax = lightMax,
    )
    state?.let {
        ledger = ledger.copy(
            states = 1, screensOn = if (it.screen) 1 else 0, charging = if (it.charging) 1 else 0,
            batterySum = it.battery.coerceAtLeast(0), networks = mapOf(it.network to 1),
            locationOff = if (it.location) 0 else 1, bluetoothOff = if (it.bluetooth) 0 else 1, wifiOff = if (it.wifi) 0 else 1,
        )
    }
    own?.let { ledger = ledger.copy(own = 1, ownBands = mapOf(it.band to 1)) }
    return ledger
}
