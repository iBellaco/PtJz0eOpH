package com.example.service.screen

import android.graphics.Rect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Motor de Diseño y Calibración Geométrica Adaptativa Multipantalla para Wild Rift.
 * 
 * Garantiza que el escaneo visual y OCR funcione de forma precisa en cualquier dispositivo móvil,
 * independientemente de la resolución (HD, FHD, 2K, QHD) o relación de aspecto:
 * - Estándar 16:9 (1.777)
 * - Panorámicas 18:9 (2.000), 19.5:9 (2.167), 20:9 (2.222), 21:9 (2.333)
 * - Tablets y Plegables 4:3 (1.333), 16:10 (1.600)
 */
object AdaptiveScreenLayoutEngine {
    /** Empty allied rows have no spell column and their lane title starts
     * farther left. This additional band is lane-only, never a champion source.
     * Keep the same vertical boundary above the summoner's name. */
    fun calculateAllyLaneRect(width: Int, height: Int, slot: Int,
        config: VisionCalibrationConfig): Rect =
        calculateSlotNameRect(width, height, true, slot, config).apply {
            left = (left - height * config.nameBandScale * .075f).toInt().coerceAtLeast(0)
        }

    /** The name band belongs to one row and stops before its portrait. */
    fun calculateSlotNameRect(width: Int, height: Int, isAlly: Boolean, slot: Int,
        config: VisionCalibrationConfig): Rect {
        val center = height * (if (isAlly) config.allySlotYRatios else config.enemySlotYRatios)[slot]
        val radius = height * config.getSlotDiameter(isAlly, slot) / 2f
        val gameHeight = height * config.nameBandScale
        val bandWidth = gameHeight * .31f
        val allySlotX = config.getAllySlotX(slot)
        val avatarXs = if (isAlly && config.measuredBanGeometry &&
            abs(allySlotX - config.allyAvatarCenterX) >= .02f) listOf(
            allySlotX, config.allyAvatarCenterX
        ) else if (isAlly) listOf(allySlotX) else listOf(config.getEnemySlotX(slot))
        val avatarEdges = avatarXs.map { width * it + if (isAlly) radius else -radius }
        // An allied placeholder has a lane-only row at its slot X. Once a
        // champion is selected, Wild Rift moves that row to the shared avatar
        // column and adds spells/name text. Read the union so either state can
        // supply evidence without letting one state overwrite the other.
        val leftEdge = avatarEdges.minOrNull() ?: 0f
        val rightEdge = avatarEdges.maxOrNull() ?: 0f
        val left = (if (isAlly) leftEdge else rightEdge - bandWidth)
            .toInt().coerceIn(0, width - 1)
        val right = (if (isAlly) rightEdge + bandWidth else rightEdge)
            .toInt().coerceIn(left + 1, width)
        val top = (center - gameHeight * 0.05f).toInt().coerceIn(0, height - 1)
        // The ally's next line is the summoner name, which can itself contain a
        // champion name. Read only the title that switches from lane to champion.
        val bottom = (center + gameHeight * 0.005f).toInt().coerceIn(top + 1, height)
        return Rect(left, top, right, bottom)
    }

    // Relación de aspecto canónica de referencia para la UI de Wild Rift (16:9)
    private const val BASE_ASPECT_RATIO = 16f / 9f // ~1.7778f

    data class ScreenGeometry(
        val width: Int,
        val height: Int,
        val aspectRatio: Float,
        val isUltrawide: Boolean,
        val isTabletOrFoldable: Boolean,
        val safeHorizontalInsetRatio: Float
    )

    /**
     * Analiza las dimensiones de pantalla actuales y calcula las métricas de geometría.
     */
    fun analyzeScreen(width: Int, height: Int): ScreenGeometry {
        val w = max(width, height).toFloat()
        val h = min(width, height).toFloat().coerceAtLeast(1f)
        val ratio = w / h

        val isUltrawide = ratio > 1.85f
        val isTablet = ratio < 1.65f

        // Margen seguro adaptativo para evitar cámaras/cutouts en pantallas panorámicas
        val insetRatio = when {
            ratio >= 2.2f -> 0.045f // 20:9 o 21:9
            ratio >= 2.0f -> 0.035f // 18:9 o 19.5:9
            ratio >= 1.75f -> 0.020f // 16:9
            else -> 0.010f           // Tablets / 4:3
        }

        return ScreenGeometry(
            width = w.toInt(),
            height = h.toInt(),
            aspectRatio = ratio,
            isUltrawide = isUltrawide,
            isTabletOrFoldable = isTablet,
            safeHorizontalInsetRatio = insetRatio
        )
    }

    /**
     * Genera una configuración de calibración adaptada dinámicamente a la resolución y aspect ratio
     * del frame actual.
     */
    fun computeAdaptiveConfig(
        width: Int,
        height: Int,
        baseConfig: VisionCalibrationConfig = VisionCalibrationConfig(),
        preserveExplicitCalibration: Boolean = baseConfig != VisionCalibrationConfig()
    ): VisionCalibrationConfig {
        if (width <= 0 || height <= 0) return baseConfig

        // Wild Rift mantiene los retratos laterales anclados a los bordes y deja
        // que solamente crezca el centro en pantallas panorámicas. Una calibración
        // explícita (guardada, medida o manual) conserva sus coordenadas exactas;
        // la geometría genérica se transforma desde la referencia 16:9.
        if (preserveExplicitCalibration) return baseConfig.copy(
            allyAvatarCenterX = baseConfig.allyAvatarCenterX.coerceIn(0.005f, 0.495f),
            enemyAvatarCenterX = baseConfig.enemyAvatarCenterX.coerceIn(0.505f, 0.995f),
            allySlotXRatios = baseConfig.allySlotXRatios.map { it.coerceIn(0.005f, 0.495f) },
            enemySlotXRatios = baseConfig.enemySlotXRatios.map { it.coerceIn(0.505f, 0.995f) }
        )

        val landscapeWidth = max(width, height).toFloat()
        val landscapeHeight = min(width, height).toFloat().coerceAtLeast(1f)
        val aspect = landscapeWidth / landscapeHeight
        val scaleFactor = (BASE_ASPECT_RATIO / aspect).coerceIn(0.65f, 1.35f)

        val adaptiveAllyCenterX = (baseConfig.allyAvatarCenterX * scaleFactor).coerceIn(0.005f, 0.45f)
        val adaptiveEnemyCenterX = (1f - (1f - baseConfig.enemyAvatarCenterX) * scaleFactor)
            .coerceIn(0.55f, 0.995f)
        val adaptiveAllySlotXRatios = baseConfig.allySlotXRatios.map {
            (it * scaleFactor).coerceIn(0.005f, 0.45f)
        }
        val adaptiveEnemySlotXRatios = baseConfig.enemySlotXRatios.map {
            (1f - (1f - it) * scaleFactor).coerceIn(0.55f, 0.995f)
        }

        // Rango de búsqueda OCR adaptativo:
        // Dimensiones perfectamente simétricas e idénticas en anchura horizontal para ambos bandos (Aliado y Rival)
        // Evita que el lado aliado se extienda demasiado y evita que el lado rival corte letras finales o colisione con el carrusel.
        val ocrBoxWidth = 0.185f * scaleFactor
        val allyOcrMinX = (adaptiveAllyCenterX - 0.024f * scaleFactor).coerceIn(0.005f, 0.795f)
        val allyOcrMaxX = (allyOcrMinX + ocrBoxWidth).coerceAtMost(0.995f)

        val enemyOcrMaxX = (adaptiveEnemyCenterX + 0.024f * scaleFactor).coerceIn(0.205f, 0.995f)
        val enemyOcrMinX = (enemyOcrMaxX - ocrBoxWidth).coerceAtLeast(0.005f)

        // Header calibration is frame-relative too. Never overwrite measured
        // positions using a guessed device inset; live header detection owns alignment.

        return baseConfig.copy(
            allyAvatarCenterX = adaptiveAllyCenterX,
            enemyAvatarCenterX = adaptiveEnemyCenterX,
            avatarDiameterRatio = baseConfig.avatarDiameterRatio,
            allySlotXRatios = adaptiveAllySlotXRatios,
            enemySlotXRatios = adaptiveEnemySlotXRatios,
            allyOcrMinX = allyOcrMinX,
            allyOcrMaxX = allyOcrMaxX,
            enemyOcrMinX = enemyOcrMinX,
            enemyOcrMaxX = enemyOcrMaxX
        )
    }

    /**
     * Calcula una caja de recorte segura en coordenadas de píxeles para cualquier slot o región de interés.
     */
    fun calculateSlotCropRect(
        width: Int,
        height: Int,
        isAlly: Boolean,
        slotIndex: Int,
        config: VisionCalibrationConfig,
        preferSelectedAlly: Boolean = false
    ): Rect {
        val sIdx = slotIndex.coerceIn(0, 4)
        val allyX = if (preferSelectedAlly && isAlly) config.allyAvatarCenterX
            else config.getAllySlotX(sIdx)
        val cx = if (isAlly) (width * allyX).toInt() else (width * config.getEnemySlotX(sIdx)).toInt()
        val yRatios = if (isAlly) config.allySlotYRatios else config.enemySlotYRatios
        val cy = (height * yRatios.getOrElse(sIdx) { 0.2f + sIdx * 0.13f }).toInt()
        require(width > 0 && height > 0)
        val diam = (height * config.getSlotDiameter(isAlly, sIdx)).toInt()
            .coerceAtLeast(32).coerceAtMost(min(width, height))
        val radius = diam / 2

        val left = (cx - radius).coerceIn(0, (width - diam).coerceAtLeast(0))
        val top = (cy - radius).coerceIn(0, (height - diam).coerceAtLeast(0))
        return Rect(left, top, min(width, left + diam), min(height, top + diam))
    }

    /** Extract exactly the region published to the viewer; alignment happens once upstream. */
    fun extractSlotAvatarBitmap(
        sourceBitmap: android.graphics.Bitmap,
        width: Int,
        height: Int,
        isAlly: Boolean,
        slotIndex: Int,
        config: VisionCalibrationConfig,
        preferSelectedAlly: Boolean = false
    ): android.graphics.Bitmap? {
        val rect = calculateSlotCropRect(width, height, isAlly, slotIndex, config, preferSelectedAlly)
        return try {
            android.graphics.Bitmap.createBitmap(sourceBitmap, rect.left, rect.top, rect.width(), rect.height())
        } catch (_: IllegalArgumentException) { null }
    }
}
