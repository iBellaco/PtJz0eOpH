package com.example.data

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import kotlin.math.abs

/**
 * Lightweight usage meter initialized with the overlay session. It does not
 * keep a background polling loop: values are sampled at session start and at
 * the moment the report is sent.
 */
object DeviceDiagnosticTelemetry {
    data class Snapshot(
        val sessionDurationMs: Long = 0L,
        val applicationUsageDurationMs: Long = 0L,
        val batteryStartPercent: Int? = null,
        val batteryPercent: Int? = null,
        val batteryStartPlugged: Boolean? = null,
        val batteryPlugged: Boolean? = null,
        val batteryDrainPercent: Double? = null,
        val chargeStartMah: Double? = null,
        val chargeMah: Double? = null,
        val chargeDrainMah: Double? = null,
        val chargeMeasurementReliable: Boolean = false,
        val energyStartWh: Double? = null,
        val energyWh: Double? = null,
        val energyDrainWh: Double? = null,
        val energyMeasurementReliable: Boolean = false,
        val currentMa: Double? = null,
        val currentMaSigned: Double? = null,
        val currentDirection: String? = null,
        val voltageV: Double? = null,
        val powerW: Double? = null,
        val batteryHealth: String? = null,
        val processCpuTimeMs: Long? = null,
        val processCpuPercent: Double? = null
    )

    private data class Baseline(
        val startedAtElapsed: Long,
        val batteryPercent: Int?,
        val batteryPlugged: Boolean?,
        val chargeMah: Double?,
        val energyWh: Double?,
        val processCpuTimeMs: Long
    )

    @Volatile private var baseline: Baseline? = null
    @Volatile private var applicationStartedAtElapsed: Long? = null

    /** Starts the app/overlay usage window once for this process. */
    fun start(context: Context) {
        val now = SystemClock.elapsedRealtime()
        if (applicationStartedAtElapsed == null) applicationStartedAtElapsed = now
        if (baseline == null) {
            val state = readState(context)
            baseline = Baseline(
                startedAtElapsed = now,
                batteryPercent = state.percent,
                batteryPlugged = state.plugged,
                chargeMah = state.chargeMah,
                energyWh = state.energyWh,
                processCpuTimeMs = state.processCpuTimeMs
            )
        }
    }

    fun snapshot(context: Context): Snapshot {
        val now = SystemClock.elapsedRealtime()
        val state = readState(context)
        val start = baseline ?: Baseline(
            startedAtElapsed = now,
            batteryPercent = state.percent,
            batteryPlugged = state.plugged,
            chargeMah = state.chargeMah,
            energyWh = state.energyWh,
            processCpuTimeMs = state.processCpuTimeMs
        ).also {
            baseline = it
        }
        val appStart = applicationStartedAtElapsed ?: now
        val duration = (now - start.startedAtElapsed).coerceAtLeast(0L)
        val unpluggedWindow = start.batteryPlugged == false && state.plugged == false
        val cpuDeltaMs = (state.processCpuTimeMs - start.processCpuTimeMs).coerceAtLeast(0L)
        return Snapshot(
            sessionDurationMs = duration,
            applicationUsageDurationMs = (now - appStart).coerceAtLeast(0L),
            batteryStartPercent = start.batteryPercent,
            batteryPercent = state.percent,
            batteryStartPlugged = start.batteryPlugged,
            batteryPlugged = state.plugged,
            batteryDrainPercent = percentDelta(start.batteryPercent, state.percent, unpluggedWindow),
            chargeStartMah = start.chargeMah,
            chargeMah = state.chargeMah,
            chargeDrainMah = positiveDelta(start.chargeMah, state.chargeMah, unpluggedWindow),
            chargeMeasurementReliable = unpluggedWindow && start.chargeMah != null && state.chargeMah != null,
            energyStartWh = start.energyWh,
            energyWh = state.energyWh,
            energyDrainWh = positiveDelta(start.energyWh, state.energyWh, unpluggedWindow),
            energyMeasurementReliable = unpluggedWindow && start.energyWh != null && state.energyWh != null,
            currentMa = state.currentMa,
            currentMaSigned = state.currentMaSigned,
            currentDirection = currentDirection(state.currentMaSigned),
            voltageV = state.voltageV,
            powerW = if (state.currentMa != null && state.voltageV != null) {
                state.currentMa * state.voltageV / 1000.0
            } else null,
            batteryHealth = state.health,
            processCpuTimeMs = state.processCpuTimeMs,
            processCpuPercent = if (duration > 0L) cpuDeltaMs * 100.0 / duration else null
        )
    }

    private data class State(
        val percent: Int?,
        val plugged: Boolean?,
        val chargeMah: Double?,
        val energyWh: Double?,
        val currentMa: Double?,
        val currentMaSigned: Double?,
        val voltageV: Double?,
        val health: String?,
        val processCpuTimeMs: Long
    )

    private fun readState(context: Context): State {
        val battery = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val percent = if (level >= 0 && scale > 0) (level * 100.0 / scale).coerceIn(0.0, 100.0).toInt() else null
        val pluggedValue = battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) ?: -1
        val plugged = pluggedValue.takeIf { it >= 0 }?.let { it != 0 }
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val chargeMah = manager?.longProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
            ?.takeIf { it != Long.MIN_VALUE && it > 0L }
            ?.div(1000.0)
        val energyWh = manager?.longProperty(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER)
            ?.takeIf { it != Long.MIN_VALUE && it > 0L }
            ?.div(1_000_000_000.0)
        val currentMaSigned = manager?.intProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            ?.takeIf { it != Int.MIN_VALUE && it != 0 }
            ?.let { it.toDouble() / 1000.0 }
        val currentMa = currentMaSigned?.let(::abs)
        val voltageV = battery?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
            ?.takeIf { it > 0 }
            ?.div(1000.0)
        val health = battery?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)?.let {
            when (it) {
                BatteryManager.BATTERY_HEALTH_GOOD -> "buena"
                BatteryManager.BATTERY_HEALTH_OVERHEAT -> "sobrecalentada"
                BatteryManager.BATTERY_HEALTH_DEAD -> "agotada"
                BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "sobrevoltaje"
                BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "fallo no especificado"
                else -> null
            }
        }
        return State(
            percent = percent,
            plugged = plugged,
            chargeMah = chargeMah,
            energyWh = energyWh,
            currentMa = currentMa,
            currentMaSigned = currentMaSigned,
            voltageV = voltageV,
            health = health,
            processCpuTimeMs = android.os.Process.getElapsedCpuTime()
        )
    }

    private fun BatteryManager.longProperty(id: Int): Long = if (Build.VERSION.SDK_INT >= 26) {
        runCatching { getLongProperty(id) }.getOrDefault(Long.MIN_VALUE)
    } else Long.MIN_VALUE

    private fun BatteryManager.intProperty(id: Int): Int =
        runCatching { getIntProperty(id) }.getOrDefault(Int.MIN_VALUE)

    private fun positiveDelta(start: Double?, current: Double?, reliable: Boolean): Double? =
        if (reliable && start != null && current != null && start > current) (start - current).coerceAtLeast(0.0) else null

    private fun percentDelta(start: Int?, current: Int?, reliable: Boolean): Double? =
        if (reliable && start != null && current != null && start > current) (start - current).toDouble() else null

    private fun currentDirection(currentMaSigned: Double?): String? = when {
        currentMaSigned == null -> null
        currentMaSigned > 50.0 -> "cargando (sensor positivo)"
        currentMaSigned < -50.0 -> "consumiendo (sensor negativo)"
        else -> "estable"
    }
}
