package com.example

import android.app.Application
import android.graphics.*
import com.example.data.WildRiftRepository
import com.example.service.screen.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Unmodified real-frame scales plus explicitly labeled synthetic layout variations. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DraftReferenceFrameTest {
    private val captureSizes = (listOf(1280 to 579) + reportedOverlayDisplays.map {
        CaptureFrameDecoder.captureSize(it.width, it.height)
    }).distinct()
    private val expected = listOf("senna", "ornn", "mel", "volibear", "vi",
        "alistar", "caitlyn", "nocturne", "vex", "teemo")

    @Test fun measuredStartingColumnFollowsVisibleRingsAndExplicitSlotEditsTakePriority() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("vision_calibration_prefs", 0)
        val source = javaClass.getResourceAsStream("/portraits/draft-ten-selected.jpg").use { BitmapFactory.decodeStream(it)!! }
        val frame = Bitmap.createScaledBitmap(source, 1280, 576, true)
        val scanner = DraftVisionScanner
        try {
            org.robolectric.shadows.ShadowBuild.setManufacturer("Xiaomi")
            org.robolectric.shadows.ShadowBuild.setModel("24122RKC7G")
            prefs.edit().clear().commit()
            scanner.initCalibration(context)
            val aligned = scanner.configForFrame(frame)
            assertEquals(92f, aligned.getAllySlotX(0) * frame.width, 6f)
            val measured = scanner.calibrationConfig
            assertEquals(.0921875f, measured.getAllySlotX(0), .0001f)
            assertEquals(.11875f, measured.allyAvatarCenterX, .0001f)
            assertEquals(.909375f, aligned.getEnemySlotX(0), .0001f)
            assertEquals(measured.banRegions(true), aligned.banRegions(true))
            val bansEdited = measured.adjustBanSlot(true, 2, deltaY = .005f)
            scanner.updateCalibration(context, bansEdited)
            scanner.initCalibration(context)
            val reopened = scanner.configForFrame(frame)
            assertEquals(92f, reopened.getAllySlotX(0) * frame.width, 6f)
            assertEquals(bansEdited.banRegions(true), reopened.banRegions(true))
            val edited = measured.adjustDraftSlot(true, 0, deltaX = .01f)
            scanner.updateCalibration(context, edited)
            assertEquals(edited.getAllySlotX(0), scanner.configForFrame(frame).getAllySlotX(0), .0001f)
        } finally {
            frame.recycle()
            source.recycle()
            prefs.edit().clear().commit()
            org.robolectric.shadows.ShadowBuild.reset()
            scanner.initCalibration(context)
        }
    }

    @Test fun oppoManualBanRowsRemainInCapturedCoordinatesWhileSlotsUseTheirOwnColumns() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("vision_calibration_prefs", 0)
        prefs.edit().clear().commit()
        val frame = Bitmap.createBitmap(1280, 587, Bitmap.Config.ARGB_8888)
        try {
            org.robolectric.shadows.ShadowBuild.setManufacturer("OPPO")
            org.robolectric.shadows.ShadowBuild.setModel("CPH2791")
            DraftVisionScanner.initCalibration(context)
            val aligned = DraftVisionScanner.configForFrame(frame, refreshGeometry = true)
            val measured = DraftVisionScanner.calibrationConfig
            assertTrue(measured.manualAllyBans)
            assertTrue(measured.manualEnemyBans)
            assertEquals(measured.allyBanXRatios, aligned.allyBanXRatios)
            assertEquals(measured.enemyBanXRatios, aligned.enemyBanXRatios)
            assertEquals(measured.allyBanYRatios, aligned.allyBanYRatios)
            assertEquals(measured.enemyBanYRatios, aligned.enemyBanYRatios)
            assertEquals(.12303629f, aligned.getAllySlotX(0), .000001f)
            assertEquals(.90703124f, aligned.getEnemySlotX(0), .000001f)
        } finally {
            frame.recycle()
            prefs.edit().clear().commit()
            org.robolectric.shadows.ShadowBuild.reset()
            DraftVisionScanner.initCalibration(context)
        }
    }

    @Test fun calibrationRestartInvalidatesViewportEvenAtTheSameCaptureSize() {
        val context = RuntimeEnvironment.getApplication()
        val preferences = context.getSharedPreferences("vision_calibration_prefs", 0)
        preferences.edit().clear().commit()
        val source = javaClass.getResourceAsStream("/portraits/draft-ten-selected.jpg").use { BitmapFactory.decodeStream(it)!! }
        val width = 1728
        val height = 1080
        val gameHeight = source.height * width / source.width
        val top = (height - gameHeight) / 2
        val plain = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val letterboxed = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(100))
            Canvas(plain).drawColor(Color.rgb(30, 35, 45))
            DraftVisionScanner.initCalibration(context)
            DraftVisionScanner.configForFrame(plain)
            Canvas(letterboxed).apply {
                drawColor(Color.BLACK)
                drawBitmap(source, null, Rect(0, top, width, top + gameHeight), Paint(Paint.FILTER_BITMAP_FLAG))
            }
            DraftVisionScanner.initCalibration(context)
            val aligned = DraftVisionScanner.configForFrame(letterboxed)
            val crop = AdaptiveScreenLayoutEngine.calculateSlotCropRect(width, height, true, 0, aligned)
            assertEquals(top + 110f * gameHeight / source.height, crop.exactCenterY(), 5f)
        } finally {
            source.recycle(); plain.recycle(); letterboxed.recycle()
            preferences.edit().clear().commit()
            DraftVisionScanner.initCalibration(context)
        }
    }

    @Test fun tenRealPortraitsRemainInTheirOwnSlotsAcrossCaptureSizesAndLetterboxing() {
        val context = RuntimeEnvironment.getApplication()
        WildRiftRepository.initChampions(context, forceReload = true)
        val failures = mutableListOf<String>()
        val source = javaClass.getResourceAsStream("/portraits/draft-ten-selected.jpg").use { BitmapFactory.decodeStream(it)!! }
        try {
            for ((w, h) in captureSizes) {
                val frame = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                try {
                    val scale = minOf(w.toFloat()/source.width, h.toFloat()/source.height)
                    val rw = (source.width*scale).toInt(); val rh = (source.height*scale).toInt()
                    val viewport = Rect((w-rw)/2, (h-rh)/2, (w-rw)/2+rw, (h-rh)/2+rh)
                    Canvas(frame).apply { drawColor(Color.BLACK); drawBitmap(source, null, viewport, Paint(Paint.FILTER_BITMAP_FLAG)) }
                    val detected = DraftFrameGeometry.contentBounds(frame)
                    assertEquals("Viewport $w/$h", viewport, detected)
                    for (prior in listOf(VisionCalibrationConfig(), VisionCalibrationConfig.defaultsForDevice("Xiaomi", "2412DPC0AG"))) {
                    val config = DraftFrameGeometry.forViewport(prior, detected, w, h)
                    // Alignment is exercised on the actual frame, not on synthetic rings.
                    val aligned = DraftRingAlignment.align(frame, config, null)
                    for (index in expected.indices) {
                        val ally = index < 5; val slot = index % 5
                        val crop = AdaptiveScreenLayoutEngine.extractSlotAvatarBitmap(frame,w,h,ally,slot,aligned)!!
                        try {
                            val ranked = LiteRTVisionClassifier.rankSlotPortrait(crop,ally,context)
                            val label = "$w/$h prior ${prior.allyAvatarCenterX} slot $index at ${if(ally) aligned.getAllySlotX(slot) else aligned.getEnemySlotX(slot)},${(if(ally) aligned.allySlotYRatios else aligned.enemySlotYRatios)[slot]}"
                            if (ranked.first().first.id != expected[index]) failures += "$label identity: ${ranked.take(3).map { it.first.id to it.second }}"
                            if (!PortraitMatcher.accepts(ranked[0].second, ranked[1].second, .80f))
                                failures += "$label confidence ${ranked.take(2).map { it.first.id to it.second }}"
                            kotlinx.coroutines.runBlocking {
                                LiteRTVisionClassifier.reset()
                                LiteRTVisionClassifier.setThreshold(.80f, context)
                                var confirmed: String? = null
                                repeat(2) {
                                    confirmed = LiteRTVisionClassifier.executeTenthPickInference(crop, ally,
                                        emptySet(), 9, slot, context)?.first?.id
                                }
                                if (confirmed != expected[index]) failures += "$label stable: $confirmed, ring=${LiteRTVisionClassifier.hasSlotRing(crop,ally)}, ${LiteRTVisionClassifier.reportFlow.value.decisionReason}"
                            }
                        } finally { crop.recycle() }
                    }
                    }
                } finally { frame.recycle() }
            }
        } finally { source.recycle() }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun realBansAreRecognizedInsideLetterboxedSurfaces() {
        val context = RuntimeEnvironment.getApplication()
        WildRiftRepository.initChampions(context, forceReload = true)
        val source = javaClass.getResourceAsStream("/portraits/draft-ten-selected.jpg").use { BitmapFactory.decodeStream(it)!! }
        val expectedBans = listOf("mordekaiser", "kayn", "jhin", "gwen", "hwei",
            "mordekaiser", "syndra", "cho_gath", "hwei", "soraka")
        try { for ((w,h) in captureSizes) {
            val frame=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            try {
                val scale=minOf(w.toFloat()/source.width,h.toFloat()/source.height)
                val rw=(source.width*scale).toInt();val rh=(source.height*scale).toInt()
                val area=Rect((w-rw)/2,(h-rh)/2,(w-rw)/2+rw,(h-rh)/2+rh)
                Canvas(frame).apply { drawColor(Color.BLACK);drawBitmap(source,null,area,Paint(Paint.FILTER_BITMAP_FLAG)) }
                val observations=LiteRTVisionClassifier.findHeaderBanObservations(frame,context,emptyList())
                    .sortedWith(compareBy({it.side.ordinal},{it.region.x}))
                assertEquals("Bans $w/$h",expectedBans,observations.map { it.championId })
                assertTrue(observations.all { it.region.y*h in area.top.toFloat()..area.top+area.height()*.12f })
            } finally { frame.recycle() }
        } } finally { source.recycle() }
    }

    @Test fun changedCentralArtworkDoesNotChangeSidePortraitsOrBans() {
        val context = RuntimeEnvironment.getApplication()
        WildRiftRepository.initChampions(context, forceReload = true)
        val source = javaClass.getResourceAsStream("/portraits/draft-ten-selected.jpg").use { BitmapFactory.decodeStream(it)!! }
        try { for (color in listOf(Color.BLACK, Color.CYAN, Color.MAGENTA)) {
            val frame = source.copy(Bitmap.Config.ARGB_8888, true)
            try {
                Canvas(frame).drawRect(290f, 75f, 1030f, 470f, Paint().apply { this.color = color })
                val aligned = DraftRingAlignment.align(frame, VisionCalibrationConfig(), null)
                for (index in expected.indices) {
                    val crop = AdaptiveScreenLayoutEngine.extractSlotAvatarBitmap(frame, frame.width, frame.height, index < 5, index % 5, aligned)!!
                    try {
                        val ranked = LiteRTVisionClassifier.rankSlotPortrait(crop, index < 5, context)
                        assertEquals("Central variant $color slot $index", expected[index], ranked.first().first.id)
                        assertTrue(PortraitMatcher.accepts(ranked[0].second, ranked[1].second, .80f))
                    } finally { crop.recycle() }
                }
                assertEquals(10, LiteRTVisionClassifier.findHeaderBanObservations(frame, context, emptyList()).size)
            } finally { frame.recycle() }
        } } finally { source.recycle() }
    }

    @Test fun changedPortraitOrderIsRecognizedInsteadOfRememberingReferenceSlots() {
        val context = RuntimeEnvironment.getApplication()
        WildRiftRepository.initChampions(context, forceReload = true)
        val source = javaClass.getResourceAsStream("/portraits/draft-ten-selected.jpg").use { BitmapFactory.decodeStream(it)!! }
        val failures = mutableListOf<String>()
        try {
            val original = DraftRingAlignment.align(source, VisionCalibrationConfig(), null)
            for (shift in listOf(1, 3)) {
                val frame = source.copy(Bitmap.Config.ARGB_8888, true)
                try {
                    val canvas = Canvas(frame)
                    for (ally in listOf(true, false)) for (slot in 0..4) {
                        val from = AdaptiveScreenLayoutEngine.calculateSlotCropRect(source.width,source.height,ally,(slot+shift)%5,original)
                        val to = AdaptiveScreenLayoutEngine.calculateSlotCropRect(source.width,source.height,ally,slot,original)
                        canvas.drawBitmap(source, from, to, Paint(Paint.FILTER_BITMAP_FLAG))
                    }
                    // Synthetic permutation, independent expected identities; not a physical match.
                    val aligned = DraftRingAlignment.align(frame, original, null)
                    for (ally in listOf(true, false)) for (slot in 0..4) {
                        val crop = AdaptiveScreenLayoutEngine.extractSlotAvatarBitmap(frame,frame.width,frame.height,ally,slot,aligned)!!
                        try {
                            val ranked = LiteRTVisionClassifier.rankSlotPortrait(crop,ally,context)
                            val want = expected[(if (ally) 0 else 5)+(slot+shift)%5]
                            val rect = AdaptiveScreenLayoutEngine.calculateSlotCropRect(frame.width,frame.height,ally,slot,aligned)
                            val oldRect = AdaptiveScreenLayoutEngine.calculateSlotCropRect(frame.width,frame.height,ally,slot,original)
                            if (want != ranked[0].first.id || !PortraitMatcher.accepts(ranked[0].second,ranked[1].second,.80f)) {
                                val baseline = AdaptiveScreenLayoutEngine.extractSlotAvatarBitmap(frame,frame.width,frame.height,ally,slot,original)!!
                                try {
                                    val before = LiteRTVisionClassifier.rankSlotPortrait(baseline,ally,context)
                                    failures += "shift=$shift ally=$ally slot=$slot wanted=$want rect=$rect prior=$oldRect before=${before.take(2).map { it.first.id to it.second }} after=${ranked.take(2).map { it.first.id to it.second }}"
                                } finally { baseline.recycle() }
                            }
                        } finally { crop.recycle() }
                    }
                } finally { frame.recycle() }
            }
        } finally { source.recycle() }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun viewportAndMaskMappingRemainConsistentAcrossDenseSizeMatrix() {
        // Geometry only: not a claim of recognition or physical device testing at these sizes.
        val base = VisionCalibrationConfig()
        var checked = 0
        for (width in 640..3840 step 37) for (height in 360..2160 step 31) {
            val scale = minOf(width / 1280.0, height / 579.0)
            val w = (1280 * scale).toInt(); val h = (579 * scale).toInt()
            val bounds = Rect((width-w)/2, (height-h)/2, (width-w)/2+w, (height-h)/2+h)
            val mapped = DraftFrameGeometry.forViewport(base, bounds, width, height)
            for (index in 0..4) {
                assertEquals(bounds.left + base.getAllySlotX(index)*w, mapped.getAllySlotX(index)*width, .002f)
                assertEquals(bounds.top + base.enemySlotYRatios[index]*h, mapped.enemySlotYRatios[index]*height, .002f)
            }
            val mask = CaptureCoordinateSpace.map(Rect(0,0,1280,579),1280,579,width,height)
            assertTrue(mask.left >= 0 && mask.top >= 0 && mask.right <= width && mask.bottom <= height)
            assertTrue(kotlin.math.abs(mask.left-bounds.left) <= 1 && kotlin.math.abs(mask.top-bounds.top) <= 1)
            checked++
        }
        val report = java.io.File("build/reports/scanner-multidevice/geometry-transformations.json")
        report.parentFile.mkdirs()
        report.writeText(org.json.JSONObject().put("status", "PASS").put("cases", checked)
            .put("evidenceType", "geometry-only-not-image-recognition")
            .put("widthRange", org.json.JSONArray(listOf(640, 3840, 37)))
            .put("heightRange", org.json.JSONArray(listOf(360, 2160, 31))).toString(2))
    }

    @Test fun manualHeaderGeometryIsNotReplacedAndOrientationProfilesAreDistinct() {
        val manual = VisionCalibrationConfig().copy(topAllyXRatios=List(5){.04f+it*.04f})
        for ((w,h) in listOf(1280 to 720,2688 to 1216,1024 to 768)) {
            assertEquals(manual.topAllyXRatios,AdaptiveScreenLayoutEngine.computeAdaptiveConfig(w,h,manual).topAllyXRatios)
        }
        assertNotEquals(VisionCalibrationConfig.captureProfileKey(1280,720),VisionCalibrationConfig.captureProfileKey(720,1280))
    }
}
