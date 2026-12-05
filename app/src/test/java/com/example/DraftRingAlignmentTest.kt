package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import com.example.service.screen.DraftRingAlignment
import com.example.service.screen.VisionCalibrationConfig
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DraftRingAlignmentTest {
    @Test fun xiaomiStaticEnemySlotsIgnorePortraitRingChanges() {
        val base = requireNotNull(VisionCalibrationConfig.measuredDefaultForCapture(
            "Xiaomi", "24122RKC7G", 1280, 576))
        val frame = Bitmap.createBitmap(1280, 576, Bitmap.Config.ARGB_8888)
        try {
            val canvas = android.graphics.Canvas(frame)
            canvas.drawColor(android.graphics.Color.rgb(10, 15, 30))
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = 4f
                color = android.graphics.Color.RED
            }
            for (slot in 0..4) canvas.drawCircle(1120f, 576 * base.enemySlotYRatios[slot],
                576 * base.getSlotDiameter(false, slot) / 2, paint)
            val aligned = DraftRingAlignment.align(frame, base, null, alignEnemy = false)
            val stable = com.example.service.screen.DraftGeometryStability().update(
                aligned, enemyMeasured = false, baseline = base, frameHeight = frame.height)
            assertEquals(base.enemySlotXRatios, stable.enemySlotXRatios)
            assertEquals(base.enemySlotYRatios, stable.enemySlotYRatios)
            assertEquals(base.enemySlotDiameterRatios, stable.enemySlotDiameterRatios)
        } finally { frame.recycle() }
    }

    @Test fun marginalScaleEvidenceDoesNotReplaceTheNativeResampledPortraits() {
        val source = javaClass.getResourceAsStream("/portraits/draft-ten-selected.jpg").use {
            BitmapFactory.decodeStream(it)!!
        }
        try {
            for ((w, h, edgeAnchored) in listOf(Triple(1920, 864, false), Triple(1728, 1080, true))) {
                val frame = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                try {
                    val scale = if (edgeAnchored) h / 579f else minOf(w / 1280f, h / 579f)
                    val rw = if (edgeAnchored) w else (1280 * scale).toInt()
                    val rh = if (edgeAnchored) h else (579 * scale).toInt()
                    val left = (w - rw) / 2
                    val top = (h - rh) / 2
                    android.graphics.Canvas(frame).apply {
                        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
                        if (edgeAnchored) {
                            drawColor(android.graphics.Color.rgb(10, 15, 30))
                            drawBitmap(source, Rect(0, 0, 280, 579), Rect(0, 0, (280 * scale).toInt(), h), paint)
                            drawBitmap(source, Rect(1040, 0, 1280, 579), Rect(w - (240 * scale).toInt(), 0, w, h), paint)
                        } else {
                            drawColor(android.graphics.Color.BLACK)
                            drawBitmap(source, null, Rect(left, top, left + rw, top + rh), paint)
                        }
                    }
                    val base = com.example.service.screen.DraftFrameGeometry.forViewport(VisionCalibrationConfig(),
                        com.example.service.screen.DraftFrameGeometry.contentBounds(frame), w, h)
                    val aligned = DraftRingAlignment.align(frame, base, null)
                    val ys = listOf(110f, 188f, 265f, 343f, 420f)
                    for (slot in 0..4) {
                        val rect = com.example.service.screen.AdaptiveScreenLayoutEngine.calculateSlotCropRect(w, h, true, slot, aligned)
                        val expectedX = if (edgeAnchored) 92f * scale else left + 92f * rw / 1280
                        val error = kotlin.math.hypot(rect.exactCenterX() - expectedX,
                            rect.exactCenterY() - top - ys[slot] * rh / 579) * 579 / rh
                        assertTrue("$w/$h row=$slot: $error reference pixels", error <= 6f)
                        assertEquals("$w/$h row=$slot diameter", base.getSlotDiameter(true, slot),
                            aligned.getSlotDiameter(true, slot), .0001f)
                    }
                } finally { frame.recycle() }
            }
        } finally { source.recycle() }
    }

    @Test fun anAdditionalWeakRimCannotRescaleBetterCentredAlliedRows() {
        val source = javaClass.getResourceAsStream("/portraits/draft-ten-selected.jpg").use {
            BitmapFactory.decodeStream(it)!!
        }
        val frame = Bitmap.createScaledBitmap(source, 1920, 869, true)
        try {
            val aligned = DraftRingAlignment.align(frame, VisionCalibrationConfig(), null)
            val ys = listOf(110f, 188f, 265f, 343f, 420f)
            for (slot in 0..4) {
                val rect = com.example.service.screen.AdaptiveScreenLayoutEngine.calculateSlotCropRect(frame.width, frame.height, true, slot, aligned)
                val error = kotlin.math.hypot(rect.exactCenterX() - 92f * 1920 / 1280,
                    rect.exactCenterY() - ys[slot] * frame.height / 579) * 579 / frame.height
                assertTrue("Resampled ally $slot: $error reference pixels", error <= 6f)
            }
        } finally { frame.recycle(); source.recycle() }
    }

    @Test fun blackBarsDoNotConsumeTheRingMeasurementResolution() {
        val source = javaClass.getResourceAsStream("/portraits/draft-ten-selected.jpg").use {
            BitmapFactory.decodeStream(it)!!
        }
        val frame = Bitmap.createBitmap(1728, 1080, Bitmap.Config.ARGB_8888)
        val content = Bitmap.createScaledBitmap(source, frame.width, source.height * frame.width / source.width, true)
        try {
            val top = (frame.height - content.height) / 2
            val bounds = Rect(0, top, frame.width, top + content.height)
            android.graphics.Canvas(frame).apply {
                drawColor(android.graphics.Color.BLACK)
                drawBitmap(content, null, bounds, android.graphics.Paint())
            }
            val base = VisionCalibrationConfig()
            val direct = DraftRingAlignment.align(content, base, null)
            val framedBase = com.example.service.screen.DraftFrameGeometry.forViewport(base, bounds, frame.width, frame.height)
            val measured = DraftRingAlignment.align(frame, framedBase, null)
            val transformed = com.example.service.screen.DraftFrameGeometry.forViewport(direct, bounds, frame.width, frame.height)
            val expectedYs = listOf(110f, 188f, 265f, 343f, 420f)
            for (slot in 0..4) {
                assertEquals(transformed.getAllySlotX(slot), measured.getAllySlotX(slot), .002f)
                assertEquals(transformed.allySlotYRatios[slot], measured.allySlotYRatios[slot], .002f)
                assertEquals(transformed.getSlotDiameter(true, slot), measured.getSlotDiameter(true, slot), .002f)
                val error = kotlin.math.hypot(
                    measured.getAllySlotX(slot) * frame.width - 92f * frame.width / source.width,
                    measured.allySlotYRatios[slot] * frame.height - top - expectedYs[slot] * content.height / source.height
                ) * source.height / content.height
                assertTrue("Letterboxed ally $slot: $error reference pixels", error <= 6f)
            }
        } finally { frame.recycle(); content.recycle(); source.recycle() }
    }

    @Test fun mixedAlliedRowsAndOneVisibleRowKeepTheirOwnCentersAcrossDimensions() {
        for ((w, h) in listOf(1280 to 587, 1920 to 869, 1728 to 1080)) {
            for (visible in listOf((0..4).toSet(), setOf(0, 1, 2, 3), setOf(0, 1), setOf(3))) {
                val base = VisionCalibrationConfig()
                val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                try {
                    val canvas = android.graphics.Canvas(image)
                    canvas.drawColor(android.graphics.Color.rgb(10, 15, 30))
                    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                    for (slot in visible) {
                        val cx = w * if (slot < 3) .09f else .125f
                        val cy = h * base.allySlotYRatios[slot]
                        val radius = h * base.getSlotDiameter(true, slot) / 2
                        paint.style = android.graphics.Paint.Style.FILL
                        paint.color = android.graphics.Color.WHITE
                        canvas.drawCircle(cx, cy, radius * .35f, paint)
                        paint.style = android.graphics.Paint.Style.STROKE
                        paint.strokeWidth = h * .006f
                        paint.color = android.graphics.Color.rgb(30, 190, 220)
                        canvas.drawCircle(cx, cy, radius, paint)
                    }
                    val saved = base.copy(
                        allySlotXRatios = List(5) { .13f + it * .004f },
                        allySlotYRatios = base.allySlotYRatios.map { it + .01f },
                        allySlotDiameterRatios = base.allySlotDiameterRatios.map { it * .8f })
                    for (previous in listOf(base, saved)) {
                        val aligned = DraftRingAlignment.align(image, base, null, previous = previous)
                        for (slot in 0..4) {
                            val expected = if (slot !in visible) previous.getAllySlotX(slot)
                                else if (slot < 3) .09f else .125f
                            assertEquals("$w/$h row=$slot visible=$visible", expected, aligned.getAllySlotX(slot), .008f)
                            if (slot !in visible) {
                                assertEquals(previous.getAllySlotX(slot), aligned.getAllySlotX(slot), 0f)
                                assertEquals(previous.allySlotYRatios[slot], aligned.allySlotYRatios[slot], 0f)
                                assertEquals(previous.getSlotDiameter(true, slot), aligned.getSlotDiameter(true, slot), 0f)
                            }
                        }
                        assertEquals(previous.enemySlotXRatios, aligned.enemySlotXRatios)
                    }
                } finally { image.recycle() }
            }
        }
    }
    @Test fun missingRingsPreserveMeasuredColumnsInsteadOfRestoringDefaults() {
        val base = VisionCalibrationConfig()
        val previous = base.copy(allyAvatarCenterX = .125f, allySlotXRatios = List(5) { .125f },
            allySlotDiameterRatios = base.allySlotDiameterRatios.map { it * .8f })
        val image = Bitmap.createBitmap(1280, 590, Bitmap.Config.ARGB_8888)
        try {
            assertEquals(previous, DraftRingAlignment.align(image, base, null, previous = previous))
        } finally { image.recycle() }
    }

    @Test fun insetColumnsAndHudSizesAreMeasuredWithoutModelCoordinates() {
        // Synthetic rings, not a physical-device test or the tester's original capture.
        for ((w, h) in listOf(1280 to 587, 1280 to 590, 1728 to 1080, 1800 to 1080, 1920 to 864)) {
            for (hudScale in listOf(.8f, 1.2f)) {
                val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                try {
                    val canvas = android.graphics.Canvas(image)
                    canvas.drawColor(android.graphics.Color.rgb(10, 15, 30))
                    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                    val base = VisionCalibrationConfig()
                    for (ally in listOf(true, false)) for (slot in 0..4) {
                        val x = w * if (ally) .125f else .906f
                        val y = h * (if (ally) base.allySlotYRatios else base.enemySlotYRatios)[slot]
                        val radius = h * .055f * hudScale
                        paint.style = android.graphics.Paint.Style.FILL
                        paint.color = android.graphics.Color.WHITE
                        canvas.drawCircle(x, y, radius * .35f, paint)
                        paint.style = android.graphics.Paint.Style.STROKE
                        paint.strokeWidth = h * .006f
                        paint.color = if (ally) android.graphics.Color.rgb(30,190,220)
                            else android.graphics.Color.rgb(220,40,60)
                        canvas.drawCircle(x, y, radius, paint)
                    }
                    val aligned = DraftRingAlignment.align(image, base, null)
                    for (slot in 0..4) {
                        assertEquals("$w x $h scale=$hudScale ally", .125f, aligned.getAllySlotX(slot), .008f)
                        assertEquals("$w x $h scale=$hudScale ally diameter", .11f * hudScale,
                            aligned.getSlotDiameter(true, slot), .006f)
                        assertEquals("$w x $h scale=$hudScale rival", .906f, aligned.getEnemySlotX(slot), .008f)
                        // Both renderer and recognizer consume these same measured circles.
                        for (ally in listOf(true, false)) {
                            val rect = com.example.service.screen.AdaptiveScreenLayoutEngine.calculateSlotCropRect(w,h,ally,slot,aligned)
                            assertTrue(rect.left >= 0 && rect.right <= w && rect.top >= 0 && rect.bottom <= h)
                        }
                    }
                } finally { image.recycle() }
            }
        }
    }
    @Test fun twoIncoherentRingsCannotRescaleOrTranslateTheWholeColumn() {
        val ys = VisionCalibrationConfig().enemySlotYRatios
        assertEquals(ys, DraftRingAlignment.alignRows(ys,579,32,listOf(0 to 87,3 to 343)))
        assertEquals(ys, DraftRingAlignment.alignRows(ys,579,32,listOf(0 to 109,3 to 366)))
    }
    @Test fun twoCoherentRingsCanTranslateButNotStretchTheGrid() {
        val ys = VisionCalibrationConfig().enemySlotYRatios
        val result = DraftRingAlignment.alignRows(ys,579,32,listOf(0 to 119,3 to 352))
        ys.indices.forEach { assertEquals(ys[it]+10f/579,result[it],.002f) }
    }
    @Test fun aNoisyPortraitCannotPullItsRowAwayFromTheFittedGrid() {
        val ys = VisionCalibrationConfig().enemySlotYRatios
        val result = DraftRingAlignment.alignRows(ys, 768, 42,
            listOf(0 to 151, 1 to 252, 2 to 353, 3 to 455, 4 to 556))
        assertEquals(ys[0] * 768 + 2, result[0] * 768, 3f)
    }
    @Test fun anIndependentlyDetectedForeignColumnCanStillRecoverItsInitialSpacing() {
        val ys = VisionCalibrationConfig.defaultsForDevice("Xiaomi","2412DPC0AG").enemySlotYRatios
        val observations = listOf(1 to 190, 4 to 419)
        val result = DraftRingAlignment.alignRows(ys,579,32,observations,recoverForeignColumn=true)
        observations.forEach { (slot,y) -> assertEquals(y.toFloat()/579,result[slot],.002f) }
        assertNotEquals(ys,result)
    }
    @Test fun s26VisibleRivalRingsReplaceAnotherPhonesCoordinates() {
        val bitmap = javaClass.getResourceAsStream("/s26/draft.jpg").use { BitmapFactory.decodeStream(it)!! }
        try {
            val aligned = DraftRingAlignment.align(bitmap, VisionCalibrationConfig(), Rect(60, 0, 590, 591), ignoreDebugRings = true)
            assertEquals(1168f / 1280f, aligned.enemyAvatarCenterX, .012f)
            assertTrue(aligned.enemySlotXRatios.all { kotlin.math.abs(it - 1168f / 1280f) < .012f })
            assertEquals(VisionCalibrationConfig().allySlotXRatios, aligned.allySlotXRatios)
            val measurement = org.json.JSONObject().put("captureWidth", bitmap.width).put("captureHeight", bitmap.height)
                .put("enemyCenterX", aligned.enemyAvatarCenterX).put("status", "PASS")
            val output = java.io.File("build/reports/scanner-multidevice/s26-screenshot-alignment.json")
            output.parentFile.mkdirs()
            output.writeText(org.json.JSONObject().put("evidenceType", "original-s26-screenshot")
                .put("scope", "visible-rival-column-only-allies-occluded")
                .put("measurements", org.json.JSONArray().put(measurement)).put("physicalDeviceTested", false).toString(2))
        } finally { bitmap.recycle() }
    }
    @Test fun bothColumnsFollowVisibleRingsAcrossDifferentResolutions() {
        for ((w,h) in listOf(1280 to 579,1920 to 864)) {
            val bitmap=android.graphics.Bitmap.createBitmap(w,h,android.graphics.Bitmap.Config.ARGB_8888)
            try {
                val canvas=android.graphics.Canvas(bitmap)
                canvas.drawColor(android.graphics.Color.rgb(10,15,30))
                val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                val base=VisionCalibrationConfig()
                for (ally in listOf(true,false)) for (slot in 0..4) {
                    val cx=w*(if(ally).106f else .891f)
                    val cy=h*(if(ally)base.allySlotYRatios else base.enemySlotYRatios)[slot]
                    val radius=h*.055f
                    paint.style=android.graphics.Paint.Style.FILL
                    paint.color=android.graphics.Color.WHITE
                    canvas.drawCircle(cx,cy,radius*.35f,paint)
                    paint.style=android.graphics.Paint.Style.STROKE;paint.strokeWidth=5f
                    paint.color=if(ally)android.graphics.Color.rgb(30,190,220) else android.graphics.Color.rgb(220,40,60)
                    canvas.drawCircle(cx,cy,radius,paint)
                }
                // Reproduce a viewer still drawing the wrong default columns over the live frame.
                paint.strokeWidth=1.5f
                for(ally in listOf(true,false)) for(slot in 0..4) {
                    paint.color=if(ally)android.graphics.Color.CYAN else android.graphics.Color.RED
                    canvas.drawCircle(w*(if(ally)base.getAllySlotX(slot) else base.getEnemySlotX(slot)),
                        h*(if(ally)base.allySlotYRatios else base.enemySlotYRatios)[slot],h*.055f,paint)
                }
                val aligned=DraftRingAlignment.align(bitmap,base,null,ignoreDebugRings=true)
                assertEquals(.106f,aligned.allyAvatarCenterX,.008f)
                assertEquals(.891f,aligned.enemyAvatarCenterX,.008f)
            } finally {bitmap.recycle()}
        }
    }
    @Test fun blankImageDoesNotInventAColumn() {
        val bitmap=android.graphics.Bitmap.createBitmap(1280,591,android.graphics.Bitmap.Config.ARGB_8888)
        try { assertEquals(VisionCalibrationConfig(),DraftRingAlignment.align(bitmap,VisionCalibrationConfig(),null)) }
        finally { bitmap.recycle() }
    }

    @Test fun visibleRingsUpdateTheirOwnRowsWhenTheFrameHasAVerticalOffset() {
        val w = 1280
        val h = 591
        val bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        try {
            val canvas = android.graphics.Canvas(bitmap)
            canvas.drawColor(android.graphics.Color.rgb(10, 15, 30))
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = 5f
                color = android.graphics.Color.rgb(220, 40, 60)
            }
            val base = VisionCalibrationConfig()
            for (slot in 0..4) {
                val shiftedY = h * base.enemySlotYRatios[slot] + 10f
                canvas.drawCircle(w * .891f, shiftedY, h * .055f, paint)
                paint.style = android.graphics.Paint.Style.FILL
                paint.color = android.graphics.Color.WHITE
                canvas.drawCircle(w * .891f, shiftedY, h * .02f, paint)
                paint.style = android.graphics.Paint.Style.STROKE
                paint.color = android.graphics.Color.rgb(220, 40, 60)
            }
            val aligned = DraftRingAlignment.align(bitmap, base, null, ignoreDebugRings = true)
            assertNotNull(aligned)
            assertEquals(.891f, aligned.enemyAvatarCenterX, .008f)
            base.enemySlotYRatios.forEachIndexed { index, y ->
                assertEquals(y + 10f / h, aligned.enemySlotYRatios[index], .012f)
            }
        } finally { bitmap.recycle() }
    }
}
