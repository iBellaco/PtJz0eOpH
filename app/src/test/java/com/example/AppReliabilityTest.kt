package com.example

import com.example.data.*
import com.example.model.*
import com.example.util.CoachingGenerator
import org.junit.Assert.*
import org.junit.Test

class AppReliabilityTest {
    @Test fun draftBuildKeepsLaneCoreAndAdaptsBootsRuneAndSituationalItem() {
        val build = ChampionBuild(role = "jungle", coreItems = listOf("Eclipse"),
            bootBase = "Grebas codiciosas", situationalBoots = listOf("Botas de mercurio"),
            situationalItems = listOf("Baile de la muerte", "Fauces de Malmortius", "Colmillo de serpiente"),
            runes = "Conquistador, Triunfo, Leyenda: Velocidad, Último Esfuerzo, Revestimiento de Huesos")
        val own = Champion(id = "own", builds = listOf(build))
        val base = DraftBuildPolicy.create(own, LaneRole.JUNGLE, emptyList(), emptyList())
        val enemies = listOf("lux", "morgana").map { Champion(id = it, name = it, damageType = DamageType.MAGIC) }
        val plan = DraftBuildPolicy.create(own, LaneRole.JUNGLE, emptyList(), enemies)
        assertEquals(base.coreItems, plan.coreItems)
        assertEquals("Colmillo de serpiente", plan.situationalItems.first())
        assertEquals("Grebas codiciosas", base.boots)
        assertEquals("Botas de mercurio", plan.boots)
        assertEquals(base.runes.take(4), plan.runes.take(4))
        assertEquals(5, plan.runes.size)
        assertEquals("Perseverancia", plan.runes.last())
        assertTrue("Aplastar" in plan.spells)
        assertEquals("Aplastar", plan.spells.first())
        assertTrue(plan.adjustments.any {
            it.kind == DraftBuildAdjustmentKind.ITEM &&
                it.choice == "Colmillo de serpiente" && "lux" in it.against
        })
        assertTrue(plan.adjustments.any {
            it.kind == DraftBuildAdjustmentKind.BOOTS &&
                it.choice == "Botas de mercurio" && "lux" in it.against
        })
        assertTrue(plan.adjustments.any {
            it.kind == DraftBuildAdjustmentKind.RUNE &&
                it.choice == "Perseverancia" && "morgana" in it.against
        })
    }

    @Test fun situationalItemExplainsWhichDraftedChampionTriggeredIt() {
        val build = ChampionBuild(
            role = "top",
            coreItems = listOf("Eclipse"),
            situationalItems = listOf("Recordatorio letal")
        )
        val own = Champion(
            id = "own",
            name = "Own",
            primaryRole = LaneRole.TOP,
            damageType = DamageType.PHYSICAL,
            builds = listOf(build)
        )
        val plan = DraftBuildPolicy.create(
            own,
            LaneRole.TOP,
            emptyList(),
            listOf(Champion(id = "soraka", name = "Soraka"))
        )
        assertEquals(listOf("Soraka"), plan.situationalAgainst["Recordatorio letal"])
    }

    @Test fun situationalItemsCoverEveryConfirmedRivalAndExplainSharedCounters() {
        val build = ChampionBuild(
            role = "adc",
            coreItems = listOf("Flechas de los Yun Tal"),
            situationalItems = listOf("Recordatorio letal")
        )
        val own = Champion(
            id = "xayah",
            name = "Xayah",
            primaryRole = LaneRole.ADC,
            damageType = DamageType.PHYSICAL,
            builds = listOf(build)
        )
        val enemies = listOf(
            Champion(id = "soraka", name = "Soraka"),
            Champion(id = "lulu", name = "Lulu"),
            Champion(id = "lux", name = "Lux", damageType = DamageType.MAGIC),
            Champion(id = "morgana", name = "Morgana", damageType = DamageType.MAGIC)
        )

        val plan = DraftBuildPolicy.create(own, LaneRole.ADC, emptyList(), enemies)
        val itemAdjustments = plan.adjustments.filter { it.kind == DraftBuildAdjustmentKind.ITEM }

        assertEquals(enemies.map { it.name }.toSet(), itemAdjustments.flatMap { it.against }.toSet())
        assertTrue(itemAdjustments.all { it.reason.isNotBlank() })
        assertTrue(itemAdjustments.any { adjustment ->
            setOf("Lux", "Morgana").all { it in adjustment.against } && adjustment.reason.isNotBlank()
        })
    }

    @Test fun draftBuildReordersOnlyThatChampionsPublishedOptionsForEachSelectedThreat() {
        val build = ChampionBuild(
            role = "adc",
            coreItems = listOf("Flechas de los Yun Tal"),
            situationalItems = listOf(
                "Cañón de Fuego Rápido",
                "Colmillo de serpiente",
                "Recordatorio letal",
                "Recuerdos de Lord Dominik",
                "Arcoescudo Inmortal"
            )
        )
        val xayah = Champion(
            id = "xayah",
            name = "Xayah",
            primaryRole = LaneRole.ADC,
            damageType = DamageType.PHYSICAL,
            builds = listOf(build)
        )
        val allowed = build.situationalItems.toSet()

        val shieldPlan = DraftBuildPolicy.create(
            xayah, LaneRole.ADC, emptyList(), listOf(Champion(id = "lulu", name = "Lulu"))
        )
        assertEquals("Colmillo de serpiente", shieldPlan.situationalItems.first())
        assertEquals(listOf("Lulu"), shieldPlan.situationalAgainst["Colmillo de serpiente"])

        val healingPlan = DraftBuildPolicy.create(
            xayah, LaneRole.ADC, emptyList(), listOf(Champion(id = "soraka", name = "Soraka"))
        )
        assertEquals("Recordatorio letal", healingPlan.situationalItems.first())
        assertEquals(listOf("Soraka"), healingPlan.situationalAgainst["Recordatorio letal"])

        val frontlinePlan = DraftBuildPolicy.create(
            xayah,
            LaneRole.ADC,
            emptyList(),
            listOf(Champion(id = "nautilus", name = "Nautilus", isFrontline = true))
        )
        assertEquals("Recuerdos de Lord Dominik", frontlinePlan.situationalItems.first())
        assertEquals(listOf("Nautilus"), frontlinePlan.situationalAgainst["Recuerdos de Lord Dominik"])
        assertTrue(frontlinePlan.situationalItems.all { it in allowed })
    }

    @Test fun supportBuildPrioritizesItsPublishedProtectionWhenTheCarryIsSelected() {
        val build = ChampionBuild(
            role = "support",
            coreItems = listOf("Escudo reliquia"),
            situationalItems = listOf("Redención", "Promesa de caballero", "Convergencia de Zeke")
        )
        val support = Champion(
            id = "leona",
            name = "Leona",
            primaryRole = LaneRole.SUPPORT,
            isFrontline = true,
            builds = listOf(build)
        )
        val base = DraftBuildPolicy.create(support, LaneRole.SUPPORT, emptyList(), emptyList())
        val withCarry = DraftBuildPolicy.create(
            support,
            LaneRole.SUPPORT,
            listOf(Champion(id = "xayah", name = "Xayah", primaryRole = LaneRole.ADC)),
            emptyList()
        )
        assertTrue(base.situationalItems.isEmpty())
        assertEquals("Promesa de caballero", withCarry.situationalItems.first())
        assertEquals(listOf("Xayah"), withCarry.situationalWith["Promesa de caballero"])
        assertEquals(
            listOf("Xayah"),
            withCarry.adjustments.single { it.choice == "Promesa de caballero" }.with
        )
    }

    @Test fun draftBuildChangesThePublishedAdjustmentAndItsTargetWhenTheDraftChanges() {
        val build = ChampionBuild(
            role = "adc",
            coreItems = listOf("Flechas de los Yun Tal"),
            situationalItems = listOf("Recordatorio letal", "Colmillo de serpiente")
        )
        val own = Champion(
            id = "xayah",
            name = "Xayah",
            primaryRole = LaneRole.ADC,
            damageType = DamageType.PHYSICAL,
            builds = listOf(build)
        )

        val healing = DraftBuildPolicy.create(
            own, LaneRole.ADC, emptyList(), listOf(Champion(id = "soraka", name = "Soraka"))
        )
        val shields = DraftBuildPolicy.create(
            own, LaneRole.ADC, emptyList(), listOf(Champion(id = "lulu", name = "Lulu"))
        )

        assertEquals("Recordatorio letal", healing.adjustments.single().choice)
        assertEquals(listOf("Soraka"), healing.adjustments.single().against)
        assertEquals("Colmillo de serpiente", shields.adjustments.single().choice)
        assertEquals(listOf("Lulu"), shields.adjustments.single().against)
        assertNotEquals(healing.adjustments, shields.adjustments)
    }

    @Test fun draftBuildUsesTheChampionsPublishedPenetrationAgainstASelectedFrontline() {
        val build = ChampionBuild(
            role = "top",
            coreItems = listOf("Eclipse"),
            situationalItems = listOf("Dardos rastreademonios", "Cuchilla negra")
        )
        val fighter = Champion(
            id = "fighter",
            name = "Fighter",
            primaryRole = LaneRole.TOP,
            damageType = DamageType.PHYSICAL,
            builds = listOf(build)
        )
        val plan = DraftBuildPolicy.create(
            fighter,
            LaneRole.TOP,
            emptyList(),
            listOf(Champion(id = "nautilus", name = "Nautilus", isFrontline = true))
        )
        assertEquals("Cuchilla negra", plan.situationalItems.first())
        assertEquals(listOf("Nautilus"), plan.situationalAgainst["Cuchilla negra"])
    }

    @Test fun riskBadgeListsOnlyDistinctUnfavorableDraftedRivalsEvenWithALaneOpponent() {
        val own = Champion(id = "candidate", name = "Candidate", counteredBy = listOf("Alpha", "Beta", "Absent"))
        val enemies = listOf("Alpha", "Beta", "Neutral", "Beta").map { Champion(id = it.lowercase(), name = it) }
        fun badge(picks: List<Champion>) = WildRiftRepository.evaluateChampion(own, LaneRole.MID,
            emptyList(), picks, picks.firstOrNull()).advantageBadge
        assertEquals("RIESGO CONTRA Alpha, Beta", badge(enemies))
        assertEquals("RIESGO CONTRA Alpha", badge(enemies.take(1)))
        assertFalse(badge(enemies.slice(2..2)).contains("RIESGO"))
    }

    @Test fun particlesContinueAtTheSameSpeedAcrossTheAnimationBoundary() {
        for (trips in 2..5) {
            val seed = 0.371f
            val before = com.example.ui.components.seasonalFall(0.999f, seed, trips)
            val after = com.example.ui.components.seasonalFall(0.001f, seed, trips)
            assertEquals(0.002f * trips, after - before, 0.00001f)
        }
    }

    @Test fun operationIdentitySurvivesRestartAndSeparatesAccountsTargetsAndAmounts() {
        val disk = mutableMapOf<String, String>()
        fun restart() = PendingOperationIds({ disk[it] }, { k, v -> disk[k] = v; true }, { disk.remove(it); true })
        val fields = mapOf<String, Any>("uid" to "recipient", "amount" to 500L, "currency" to "BLUE")
        val key = EconomyRequestPolicy.operationKey("owner", "ADJUST", fields)
        assertEquals("first", restart().reserve(key, "first"))
        assertEquals("first", restart().reserve(key, "retry"))
        assertNotEquals(key, EconomyRequestPolicy.operationKey("other", "ADJUST", fields))
        assertNotEquals(key, EconomyRequestPolicy.operationKey("owner", "ADJUST", fields + ("amount" to 100)))
        assertNotEquals(key, EconomyRequestPolicy.operationKey("owner", "ADJUST", fields + ("uid" to "other")))
        assertEquals(key, EconomyRequestPolicy.operationKey("owner", "ADJUST", fields + ("amount" to 500.0)))
        restart().adopt(key, "legacy")
        assertEquals("legacy", restart().reserve(key, "ignored"))
        restart().complete(key)
        assertEquals("new", restart().reserve(key, "new"))
    }

    @Test fun failureToPersistNeverReturnsAnIdForSending() {
        val ids = PendingOperationIds({ null }, { _, _ -> false }, { false })
        assertThrows(IllegalStateException::class.java) { ids.reserve("command", "id") }
    }

    @Test fun tenVisibleChampionsAreNotAutomaticallyConfirmed() {
        assertEquals(DraftCertainty.PROVISIONAL, DraftCertaintyPolicy.selection(false, true, 10))
        assertEquals(DraftCertainty.COLLECTING, DraftCertaintyPolicy.selection(false, false, 10))
        assertEquals(DraftCertainty.CONFIRMED, DraftCertaintyPolicy.selection(true, true, 10))
        assertEquals(DraftCertainty.COLLECTING, DraftCertaintyPolicy.selection(true, true, 9))
    }

    @Test fun emailAndRoleLabelsCannotGrantAdministrationAndBansOverrideClaims() {
        assertFalse(RolePanelAccess.canOpen(RolePanel.ADMINISTRATION, "admin"))
        assertTrue(RolePanelAccess.canOpen(RolePanel.ADMINISTRATION, "free", adminClaim = true))
        assertTrue(RolePanelAccess.canOpen(RolePanel.SPONSOR, "free", adminClaim = true))
        assertFalse(RolePanelAccess.canOpenPublicPanel(RolePanel.SPONSOR, "free", adminClaim = true))
        assertFalse(RolePanelAccess.canOpenPublicPanel(RolePanel.STREAMER, "free", adminClaim = true))
        assertFalse(RolePanelAccess.canOpen(RolePanel.ADMINISTRATION, "free", "banned", true))
        assertFalse(RolePanelAccess.canRedeemEssence("free", " BANNED ", true))
        assertTrue(RolePanelAccess.canOpen(RolePanel.SPONSOR, " SPONSOR "))
        assertTrue(RolePanelAccess.canOpen(RolePanel.SPONSOR, "free", "patrocinio"))
        assertTrue(RolePanelAccess.canOpen(RolePanel.MODERATION, "moderator"))
    }

    @Test fun missingMageTopBuildIsNotFilledWithPhysicalFighterItems() {
        val mage = Champion(id = "test_mage", name = "Test", primaryRole = LaneRole.TOP, damageType = DamageType.MAGIC)
        val plan = DraftBuildPolicy.create(mage, LaneRole.TOP, emptyList(), emptyList())
        assertTrue(plan.coreItems.isEmpty())
        assertTrue(plan.runes.isEmpty())
        assertTrue(plan.reasons.any { it.contains("Base incompleta") })
        assertTrue(DraftBuildPolicy.create(mage, LaneRole.TOP, emptyList(), emptyList(), lang = "pt")
            .reasons.any { it.contains("este campeão e rota") })
    }

    @Test fun supportNeverReceivesTwoQuestItemsOrTwoKeystones() {
        val support = Champion(id = "test_support", name = "Test", primaryRole = LaneRole.SUPPORT,
            coreItems = listOf("Hoz espectral", "Baluarte de la montaña", "Escudo reliquia"),
            recommendedRunes = "Conquistador, Electrocutar")
        val plan = DraftBuildPolicy.create(support, LaneRole.SUPPORT, emptyList(), emptyList())
        assertEquals(listOf("Hoz espectral"), plan.coreItems)
        assertTrue(plan.runes.isEmpty())
    }

    @Test fun draftAdviceStatesUncertaintyAndChangesWithTheActualRival() {
        val champion = Champion(id = "own", name = "Own", tacticalAdvice = "Conserva tu control para proteger la salida.")
        val first = CoachingGenerator.generateTacticalAdvice(champion, LaneRole.JUNGLE, "es", Champion(id = "one", name = "One"))
        val second = CoachingGenerator.generateTacticalAdvice(champion, LaneRole.JUNGLE, "es", Champion(id = "two", name = "Two"))
        assertNotEquals(first, second)
        assertTrue(first.contains("no observamos vida"))
        assertTrue(first.contains("prioridad de las dos líneas"))
        val pt = CoachingGenerator.generateTacticalAdvice(champion, LaneRole.JUNGLE, "pt")
        assertTrue(pt.contains("não observamos vida"))
        assertFalse(pt.contains("Plan condicionado"))
    }
}
