package uk.co.ekult.around

import android.content.Context
import android.net.TrafficStats
import android.os.SystemClock
import android.telephony.CellSignalStrengthNr
import android.telephony.ServiceState
import android.telephony.SignalStrength
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager

/** So long the connection stays after the last data: 12.2 to 12.6 s in most of our radio log. */
private const val RESTS_AFTER_MS = 12_000L

/** Tells each change of the mobile data, on the main thread. It needs no permission. */
class MobileWatch(private val context: Context, private val onChange: (Mobile) -> Unit) {
    private val phone = context.getSystemService(TelephonyManager::class.java)
    /** Null until Android told the network. */
    var now: Mobile? = null
        private set
    private var network: String? = null
    private var sign = false
    private var power: Int? = null
    private var clean: Int? = null
    private var widths = emptyList<Int>()

    private val onPhone = object : TelephonyCallback(), TelephonyCallback.DisplayInfoListener, TelephonyCallback.SignalStrengthsListener, TelephonyCallback.ServiceStateListener {
        override fun onDisplayInfoChanged(info: TelephonyDisplayInfo) {
            network = when (info.networkType) {
                TelephonyManager.NETWORK_TYPE_LTE -> "LTE"
                TelephonyManager.NETWORK_TYPE_NR -> "NR"
                else -> "other"
            }
            sign = network == "NR" || info.overrideNetworkType == TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA || info.overrideNetworkType == TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED
            tell()
        }

        override fun onSignalStrengthsChanged(strength: SignalStrength) {
            val modern = strength.getCellSignalStrengths(CellSignalStrengthNr::class.java).firstOrNull()
            power = modern?.ssRsrp?.takeIf { it in -140..-40 }
            clean = modern?.ssSinr?.takeIf { power != null && it in -30..50 }
            tell()
        }

        override fun onServiceStateChanged(state: ServiceState) {
            widths = state.cellBandwidths.filter { it in 1..400_000 }
            tell()
        }
    }

    private var bytes = -1L
    private var flowedAt: Long? = null

    /** To be called now and then: nobody tells that data flows, or that it has stopped. */
    fun tell() {
        val time = SystemClock.elapsedRealtime()
        val all = TrafficStats.getMobileRxBytes() + TrafficStats.getMobileTxBytes()
        if (bytes >= 0 && all != bytes) flowedAt = time
        bytes = all
        val new = Mobile(network ?: return, sign, power, clean, widths, flows = flowedAt?.let { time - it < RESTS_AFTER_MS } == true)
        if (new == now) return
        now = new
        onChange(new)
    }

    fun start() = phone.registerTelephonyCallback(context.mainExecutor, onPhone)

    fun stop() = phone.unregisterTelephonyCallback(onPhone)
}
