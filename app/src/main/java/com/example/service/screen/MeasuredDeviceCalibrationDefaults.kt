package com.example.service.screen

import java.util.Locale

/**
 * Mediciones aportadas desde dispositivos físicos.
 *
 * Solo se aplican cuando coinciden fabricante, modelo y dimensiones de captura.
 * Una calibración guardada en el dispositivo siempre tiene prioridad y una
 * resolución coincidente, por sí sola, nunca selecciona el perfil de otro móvil.
 */
internal object MeasuredDeviceCalibrationDefaults {
    private data class Profile(
        val manufacturer: String,
        val model: String,
        val landscapeWidth: Int,
        val landscapeHeight: Int,
        val config: VisionCalibrationConfig
    )

    /**
     * Exact physical reference supplied by the owner. The second entry is the
     * 1920x869 surface produced by MediaProjection on the same device; it is
     * an alias of the same normalized geometry, not a profile shared by
     * resolution with another model.
     */
    private val nubiaNx789jReference = VisionCalibrationConfig().copy(
        allyAvatarCenterX = .072f,
        enemyAvatarCenterX = .959f,
        avatarDiameterRatio = .11f,
        allySlotXRatios = List(5) { .072f },
        allySlotYRatios = listOf(.188f, .324f, .458f, .591f, .725f),
        allySlotDiameterRatios = listOf(.11f, .11f, .11f, .11f, .105f),
        enemySlotXRatios = List(5) { .959f },
        enemySlotYRatios = listOf(.188f, .324f, .457f, .590f, .722f),
        enemySlotDiameterRatios = List(5) { .11f },
        allyBanXRatios = listOf(.028f, .064f, .100f, .136f, .172f),
        allyBanYRatios = List(5) { .052f },
        allyBanDiameterRatios = List(5) { .06f },
        manualAllyBans = false,
        measuredBanGeometry = true,
        enemyBanXRatios = listOf(.826f, .863f, .900f, .937f, .974f),
        enemyBanYRatios = List(5) { .052f },
        enemyBanDiameterRatios = List(5) { .06f },
        manualEnemyBans = false,
        topAvatarYRatio = .045f,
        topAvatarDiameterRatio = .072f,
        topAlly5XRatio = .168f,
        topEnemy5XRatio = .974f,
        topAllyXRatios = listOf(.028f, .063f, .098f, .133f, .168f),
        topEnemyXRatios = listOf(.834f, .869f, .904f, .939f, .974f)
    )

    /**
     * Vision Draft calibration supplied from the nubia NX809J capture.
     *
     * This is a separate model from NX789J even though the physical capture
     * dimensions match. The measured ban rows and slot positions are kept
     * independently so a resolution match cannot select the wrong device.
     * The 1920x869 entry is the aligned MediaProjection surface reported for
     * the same phone.
     */
    private val nubiaNx809jReference = VisionCalibrationConfig().copy(
        allyAvatarCenterX = .07296875f,
        enemyAvatarCenterX = .9589764f,
        avatarDiameterRatio = .11f,
        allySlotXRatios = List(5) { .07296875f },
        allySlotYRatios = listOf(.188f, .324f, .457f, .590f, .722f),
        allySlotDiameterRatios = List(5) { .11f },
        enemySlotXRatios = List(5) { .9589764f },
        enemySlotYRatios = listOf(.188f, .324f, .457f, .590f, .722f),
        enemySlotDiameterRatios = List(5) { .11f },
        allyBanXRatios = List(5) { .028930817f + it * (.17358491f - .028930817f) / 4f },
        allyBanYRatios = List(5) { .052f },
        allyBanDiameterRatios = List(5) { .06f },
        manualAllyBans = false,
        measuredBanGeometry = true,
        enemyBanXRatios = listOf(.82589984f, .8629211f, .8999424f, .9369637f, .973985f),
        enemyBanYRatios = List(5) { .052f },
        enemyBanDiameterRatios = List(5) { .06f },
        manualEnemyBans = false,
        topAvatarYRatio = .045f,
        topAvatarDiameterRatio = .072f,
        topAlly5XRatio = .1680967f,
        topEnemy5XRatio = .973985f,
        topAllyXRatios = listOf(.028930817f, .063722288f, .09851376f, .13330523f, .1680967f),
        topEnemyXRatios = listOf(.833985f, .868985f, .903985f, .938985f, .973985f)
    )

    /**
     * Vision Draft calibration supplied from the Xiaomi 24122RKC7G capture.
     *
     * The new 1280x576 draft capture shows both ban rows on one horizontal
     * line at uniform spacing. Enemy pick portraits remain in a fixed column.
     * The 1920x864 and 1280x576 entries are capture
     * aliases from the same phone, not resolution-based profiles shared with
     * another device.
     */
    private val xiaomi24122rkc7gReference = VisionCalibrationConfig().copy(
        allyAvatarCenterX = .11875f,
        enemyAvatarCenterX = .909375f,
        avatarDiameterRatio = .11f,
        allySlotXRatios = List(5) { .0921875f },
        allySlotYRatios = listOf(.188f, .324f, .458f, .591f, .725f),
        allySlotDiameterRatios = listOf(.105f, .105f, .105f, .105f, .1f),
        enemySlotXRatios = List(5) { .909375f },
        enemySlotYRatios = listOf(.1875f, .31944445f, .453125f, .5868056f, .7204861f),
        enemySlotDiameterRatios = List(5) { .107f },
        allyBanXRatios = listOf(.078125f, .1140625f, .15f, .1859375f, .221875f),
        allyBanYRatios = List(5) { .052083332f },
        allyBanDiameterRatios = List(5) { .0625f },
        manualAllyBans = true,
        measuredBanGeometry = true,
        enemyBanXRatios = listOf(.778125f, .8140625f, .85f, .8859375f, .921875f),
        enemyBanYRatios = List(5) { .052083332f },
        enemyBanDiameterRatios = List(5) { .0625f },
        manualEnemyBans = true,
        topAvatarYRatio = .052083332f,
        topAvatarDiameterRatio = .0625f,
        topAlly5XRatio = .221875f,
        topEnemy5XRatio = .921875f,
        topAllyXRatios = listOf(.078125f, .1140625f, .15f, .1859375f, .221875f),
        topEnemyXRatios = listOf(.778125f, .8140625f, .85f, .8859375f, .921875f)
    )

    /**
     * Vision Draft calibration supplied from the Motorola moto g56 5G capture.
     *
     * This device has two valid horizontal positions for an allied row. An
     * empty row keeps its lane placeholder at the measured slot X; after the
     * player selects a champion, the portrait, spells and champion title move
     * to the global allied avatar column. Keeping both values is intentional:
     * collapsing them into one column makes an empty row look selected and
     * causes the OCR to associate a neighbouring ally with the wrong slot.
     * The supplied 2400x1080 screen and 1280x576 evidence are aliases of the
     * same model-specific normalized geometry.
     */
    private val motorolaMotoG56Reference = VisionCalibrationConfig().copy(
        allyAvatarCenterX = .1171875f,
        enemyAvatarCenterX = .91421247f,
        avatarDiameterRatio = .11f,
        // Empty allied placeholders (the selected rows are aligned to
        // allyAvatarCenterX by DraftRingAlignment).
        allySlotXRatios = listOf(.09018748f, .08828125f, .08828125f, .08828125f, .08828125f),
        allySlotYRatios = listOf(.1892361f, .32415208f, .45833334f, .5915132f, .7256944f),
        allySlotDiameterRatios = listOf(.105f, .105f, .105f, .105f, .1f),
        enemySlotXRatios = List(5) { .91421247f },
        enemySlotYRatios = listOf(.188f, .324f, .457f, .59f, .722f),
        enemySlotDiameterRatios = List(5) { .105f },
        allyBanXRatios = listOf(.074375f, .13f, .14625f, .1825f, .219375f),
        allyBanYRatios = List(5) { .05f },
        allyBanDiameterRatios = List(5) { .06388889f },
        manualAllyBans = false,
        measuredBanGeometry = true,
        enemyBanXRatios = listOf(.78f, .81604165f, .8520833f, .888125f, .9241667f),
        enemyBanYRatios = List(5) { .05f },
        enemyBanDiameterRatios = List(5) { .06388889f },
        manualEnemyBans = false,
        topAvatarYRatio = .045f,
        topAvatarDiameterRatio = .072f,
        topAlly5XRatio = .16712953f,
        topEnemy5XRatio = .9741347f,
        topAllyXRatios = listOf(.028f, .063f, .098f, .133f, .16712953f),
        topEnemyXRatios = listOf(.834f, .869f, .904f, .939f, .9741347f)
    )

    /**
     * Vision Draft calibration supplied from the OPPO CPH2791 capture.
     *
     * The ban rows are manual frame coordinates. They must remain independent
     * from the slot columns because the supplied capture shows the picks in
     * the expected columns while the ban circles sit on a different row.
     * 1920x881 and 1280x587 are capture aliases of the same device profile.
     */
    private val oppoCph2791Reference = VisionCalibrationConfig().copy(
        allyAvatarCenterX = .12303629f,
        enemyAvatarCenterX = .90703124f,
        avatarDiameterRatio = .11f,
        allySlotXRatios = List(5) { .12303629f },
        allySlotYRatios = listOf(.188f, .324f, .458f, .591f, .725f),
        allySlotDiameterRatios = listOf(.11f, .11f, .11f, .11f, .105f),
        enemySlotXRatios = List(5) { .90703124f },
        enemySlotYRatios = listOf(.18950696f, .3253833f, .45826235f, .5911414f, .72302145f),
        enemySlotDiameterRatios = List(5) { .11f },
        allyBanXRatios = listOf(.078402996f, .11492116f, .15143925f, .18795736f, .22447549f),
        allyBanYRatios = List(5) { .052f },
        allyBanDiameterRatios = List(5) { .06f },
        manualAllyBans = true,
        measuredBanGeometry = true,
        enemyBanXRatios = listOf(.77501595f, .8100701f, .8470363f, .8833652f, .9203314f),
        enemyBanYRatios = listOf(.05f, .048611112f, .048611112f, .05f, .05277778f),
        enemyBanDiameterRatios = List(5) { .06f },
        manualEnemyBans = true,
        topAvatarYRatio = .045f,
        topAvatarDiameterRatio = .072f,
        topAlly5XRatio = .17041795f,
        topEnemy5XRatio = .9736258f,
        topAllyXRatios = listOf(.03041795f, .06541795f, .10041795f, .13541795f, .17041795f),
        topEnemyXRatios = listOf(.8336258f, .8686258f, .9036258f, .9386258f, .9736258f)
    )

    /**
     * Vision Draft calibration supplied from the Samsung SM-S938B capture.
     *
     * The report marks both ban rows as non-manual, but it still contains
     * measured per-slot coordinates. The scanner now honors those coordinates
     * as a physical starting profile without turning them into user overrides.
     * 1920x886 and 1280x590 are capture aliases of this same device profile.
     */
    private val samsungSmS938bReference = VisionCalibrationConfig().copy(
        allyAvatarCenterX = .1140625f,
        enemyAvatarCenterX = .9164063f,
        avatarDiameterRatio = .11f,
        allySlotXRatios = List(5) { .1140625f },
        allySlotYRatios = listOf(.18819442f, .32350618f, .45583317f, .5881601f, .71949214f),
        allySlotDiameterRatios = List(5) { .11f },
        enemySlotXRatios = List(5) { .9164063f },
        enemySlotYRatios = listOf(.18819442f, .32350618f, .45583317f, .5881601f, .71949214f),
        enemySlotDiameterRatios = List(5) { .11f },
        allyBanXRatios = List(5) { .06923077f + it * (.21730769f - .06923077f) / 4f },
        allyBanYRatios = List(5) { .05f },
        allyBanDiameterRatios = List(5) { .06388889f },
        manualAllyBans = false,
        measuredBanGeometry = true,
        enemyBanXRatios = List(5) { .7826923f + it * (.9301282f - .7826923f) / 4f },
        enemyBanYRatios = List(5) { .05f },
        enemyBanDiameterRatios = List(5) { .06388889f },
        manualEnemyBans = false,
        topAvatarYRatio = .045f,
        topAvatarDiameterRatio = .072f,
        topAlly5XRatio = .17138515f,
        topEnemy5XRatio = .9734761f,
        topAllyXRatios = listOf(.03138515f, .06638515f, .10138515f, .13638515f, .17138515f),
        topEnemyXRatios = listOf(.8334761f, .8684761f, .9034761f, .9384761f, .9734761f)
    )

    private val profiles: List<Profile> = listOf(
        Profile("nubia", "NX789J", 2688, 1216, nubiaNx789jReference),
        Profile("nubia", "NX789J", 1920, 869, nubiaNx789jReference),
        Profile("nubia", "NX809J", 2688, 1216, nubiaNx809jReference),
        Profile("nubia", "NX809J", 1920, 869, nubiaNx809jReference),
        Profile("Xiaomi", "24122RKC7G", 2400, 1080, xiaomi24122rkc7gReference),
        Profile("Xiaomi", "24122RKC7G", 1920, 864, xiaomi24122rkc7gReference),
        Profile("Xiaomi", "24122RKC7G", 1280, 576, xiaomi24122rkc7gReference),
        Profile("motorola", "moto g56 5G", 2400, 1080, motorolaMotoG56Reference),
        Profile("motorola", "moto g56 5G", 1920, 864, motorolaMotoG56Reference),
        Profile("motorola", "moto g56 5G", 1280, 576, motorolaMotoG56Reference),
        Profile("OPPO", "CPH2791", 2354, 1080, oppoCph2791Reference),
        Profile("OPPO", "CPH2791", 1920, 881, oppoCph2791Reference),
        Profile("OPPO", "CPH2791", 1280, 587, oppoCph2791Reference),
        Profile("Samsung", "SM-S938B", 2340, 1080, samsungSmS938bReference),
        Profile("Samsung", "SM-S938B", 1920, 886, samsungSmS938bReference),
        Profile("Samsung", "SM-S938B", 1280, 590, samsungSmS938bReference)
    )

    /** Replace only the untouched factory Xiaomi profile (or its old interpolated row). */
    fun restoreBanRow(saved: VisionCalibrationConfig, measured: VisionCalibrationConfig?): VisionCalibrationConfig {
        if (measured !== xiaomi24122rkc7gReference) return saved
        val legacy = xiaomi24122rkc7gReference.copy(
            allyAvatarCenterX = .11662696f, enemyAvatarCenterX = .9165625f,
            allySlotXRatios = List(5) { .11662696f },
            enemySlotXRatios = List(5) { .9165625f },
            enemySlotYRatios = listOf(.18861003f, .32380405f, .4560159f, .58822775f, .71944547f),
            allyBanXRatios = listOf(.06875f, .087500006f, .13f, .1725f, .21499999f),
            allyBanYRatios = listOf(.05277778f, .06388889f, .05138889f, .043055557f, .05138889f),
            allyBanDiameterRatios = List(5) { .061111107f },
            enemyBanXRatios = listOf(.785f, .82125f, .856875f, .8925f, .93f),
            enemyBanYRatios = listOf(.05138889f, .05138889f, .05138889f, .047222223f, .05277778f),
            enemyBanDiameterRatios = List(5) { .058333334f },
            topAvatarYRatio = .045f, topAvatarDiameterRatio = .072f,
            topAlly5XRatio = .16712953f, topEnemy5XRatio = .9741347f,
            topAllyXRatios = listOf(.028f, .063f, .098f, .133f, .16712953f),
            topEnemyXRatios = listOf(.834f, .869f, .904f, .939f, .9741347f)
        )
        if (saved == legacy) return measured
        val incorrectInterpolatedXs = List(5) { .06875f + it * (.21499999f - .06875f) / 4f }
        val incorrectInterpolatedYs = List(5) { 30f / 576f }
        return if (saved == legacy.copy(allyBanXRatios = incorrectInterpolatedXs,
                allyBanYRatios = incorrectInterpolatedYs)) measured else saved
    }

    fun forCapture(
        manufacturer: String,
        model: String,
        width: Int,
        height: Int
    ): VisionCalibrationConfig? {
        if (width <= 0 || height <= 0) return null
        val normalizedManufacturer = manufacturer.trim().lowercase(Locale.ROOT)
        val normalizedModel = model.trim().lowercase(Locale.ROOT)
        val landscapeWidth = maxOf(width, height)
        val landscapeHeight = minOf(width, height)
        return profiles.firstOrNull {
            it.manufacturer.lowercase(Locale.ROOT) == normalizedManufacturer &&
                it.model.lowercase(Locale.ROOT) == normalizedModel &&
                it.landscapeWidth == landscapeWidth && it.landscapeHeight == landscapeHeight
        }?.config
    }

    /** Repairs persisted asymmetric factory rows on the two owner-reported devices. */
    fun alignReportedDeviceRows(manufacturer: String, model: String, config: VisionCalibrationConfig): VisionCalibrationConfig {
        val vendor = manufacturer.trim().lowercase(Locale.ROOT)
        val device = model.trim().lowercase(Locale.ROOT)
        val affected = (vendor == "nubia" && device == "nx809j") ||
            (vendor == "samsung" && device == "sm-s938b")
        if (!affected || !config.measuredBanGeometry) return config
        fun evenRow(values: List<Float>): List<Float> {
            if (values.size != 5) return values
            val start = values.first()
            val end = values.last()
            return List(5) { start + it * (end - start) / 4f }
        }
        val sharedBanY = ((config.allyBanYRatios + config.enemyBanYRatios).average()).toFloat()
        return config.copy(
            allySlotXRatios = List(5) { config.allyAvatarCenterX },
            allySlotYRatios = config.enemySlotYRatios,
            allySlotDiameterRatios = config.enemySlotDiameterRatios,
            allyBanXRatios = evenRow(config.allyBanXRatios),
            enemyBanXRatios = evenRow(config.enemyBanXRatios),
            allyBanYRatios = List(5) { sharedBanY },
            enemyBanYRatios = List(5) { sharedBanY },
            allyBanDiameterRatios = config.enemyBanDiameterRatios
        )
    }
}
