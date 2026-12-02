package com.example

import android.app.Application
import com.example.data.WildRiftRepository
import com.example.data.sync.GlobalMetaSyncService
import com.example.data.sync.MetaRegion
import com.example.data.sync.RegionalTierParser
import com.example.data.sync.ChampionMetaStats
import com.example.model.LaneRole
import com.example.ui.screens.publishedChampionRoles
import com.example.ui.screens.tierDisplayedStats
import com.example.ui.screens.isTierListChampionVisible
import com.example.ui.screens.tierForLane
import com.example.util.ChampionRoleAdapter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.*
import org.junit.Before
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.mockito.Mockito

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MetaRegionRegressionTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    @Before fun prepare() { WildRiftRepository.initChampions(context, forceReload = true) }
    @After fun finish() { scope.cancel() }

    @Test fun `selector order and initial choice match the restored lists`() {
        context.getSharedPreferences("app_prefs", 0).edit().clear().commit()
        GlobalMetaSyncService.loadRegion(context)
        assertEquals(listOf("GLOBAL", "EU", "NA", "SEA", "CHINA"), MetaRegion.available)
        assertEquals(listOf("GLOBAL", "CHINA"), MetaRegion.tierListSelectorRegions)
        assertEquals("GLOBAL", GlobalMetaSyncService.currentRegion.value)
        assertEquals("GLOBAL", MetaRegion.normalize("auto"))
        assertEquals("CHINA", MetaRegion.normalize("CN"))
        assertEquals("Global", MetaRegion.label("GLOBAL"))
        assertEquals("China", MetaRegion.label("CN"))
        assertEquals(listOf("1", "2", "3", "4"), MetaRegion.chinaEloOptions.map { it.id })
        assertEquals("Maestro+", MetaRegion.chinaEloLabel("2"))
        assertEquals("Global", MetaRegion.chinaEloLabel("4"))
        assertEquals("1", MetaRegion.normalizeChinaElo("unknown"))
    }
    @Test fun `saved Chinese preference remains selected persistently`() {
        val prefs = context.getSharedPreferences("app_prefs", 0)
        prefs.edit().putString("selected_meta_region", "CN").commit()
        GlobalMetaSyncService.loadRegion(context)
        assertEquals("CHINA", prefs.getString("selected_meta_region", ""))
        assertEquals("CHINA", WildRiftRepository.activeRegionName)
    }

    @Test fun `explicit selection persists after reload`() {
        for (region in MetaRegion.tierListSelectorRegions) {
            GlobalMetaSyncService.setRegion(context, region, scope)
            GlobalMetaSyncService.loadRegion(context)
            assertEquals(region, GlobalMetaSyncService.currentRegion.value)
            assertEquals(region, WildRiftRepository.activeRegionName)
        }
    }

    @Test fun `legacy server selector choice migrates to Global`() {
        val prefs = context.getSharedPreferences("app_prefs", 0)
        prefs.edit().putString("selected_meta_region", "EU").commit()
        GlobalMetaSyncService.loadRegion(context)
        assertEquals("GLOBAL", GlobalMetaSyncService.currentRegion.value)
        assertEquals("GLOBAL", prefs.getString("selected_meta_region", ""))
        assertEquals("GLOBAL", WildRiftRepository.activeRegionName)
    }
    @Test fun `Chinese classification stays separate from the Global snapshot`() {
        val baseline = WildRiftRepository.champions.toList()
        val id = baseline.first().id
        WildRiftRepository.applyRegionalTierList("GLOBAL", mapOf(RegionalTierParser.canonical(id) to "S+"))
        val chinaStats = ChampionMetaStats(52.0, 4.0, 1.0)
        WildRiftRepository.applyRegionalTierList("CN", mapOf(RegionalTierParser.canonical(id) to "A"), mapOf(RegionalTierParser.canonical(id) to chinaStats), checkedAt = 1000L)
        WildRiftRepository.selectMetaRegion("GLOBAL")
        assertEquals("S+", WildRiftRepository.champions.first().tier)
        assertFalse(WildRiftRepository.champions.first().hasRegionalStats)
        WildRiftRepository.selectMetaRegion("CN")
        assertEquals("CHINA", WildRiftRepository.activeRegionName)
        assertEquals("A", WildRiftRepository.champions.first().tier)
        assertTrue(WildRiftRepository.champions.first().hasRegionalStats)
        assertEquals(52.0, WildRiftRepository.champions.first().winrate, .001)
        WildRiftRepository.selectMetaRegion("GLOBAL")
        assertEquals("S+", WildRiftRepository.champions.first().tier)
        assertEquals(baseline.first().winrate, WildRiftRepository.champions.first().winrate, 0.0)
        assertEquals(baseline.first().winrateDelta, WildRiftRepository.champions.first().winrateDelta, 0.0)
    }
    @Test fun `late Chinese response cannot replace a selected Global list`() {
        val baseline = WildRiftRepository.champions.toList()
        WildRiftRepository.applyRegionalTierList("GLOBAL", mapOf(RegionalTierParser.canonical(baseline.first().id) to "A"))
        WildRiftRepository.selectMetaRegion("GLOBAL")
        val visible = WildRiftRepository.champions.toList()
        WildRiftRepository.applyRegionalTierList("CN", mapOf(RegionalTierParser.canonical(baseline.first().id) to "S+"))
        assertEquals(visible, WildRiftRepository.champions.toList())
    }
    @Test fun `China tier list hides champions until a complete live row arrives`() {
        WildRiftRepository.selectMetaRegion("CHINA")
        val visible = WildRiftRepository.champions.filter {
            isTierListChampionVisible(it, null, "CHINA")
        }
        assertTrue(visible.isEmpty())
        WildRiftRepository.selectMetaRegion("GLOBAL")
    }

    @Test fun `China uses the source tier and rates for the selected lane`() {
        val champion = WildRiftRepository.baseChampionsList.first()
        val id = RegionalTierParser.canonical(champion.id)
        val aggregate = ChampionMetaStats(52.0, 4.0, 1.0)
        val laneStats = mapOf(
            LaneRole.MID to ChampionMetaStats(51.0, 2.0, 0.5, tier = "B"),
            LaneRole.SUPPORT to ChampionMetaStats(56.0, 3.0, 1.5, tier = "S")
        )
        WildRiftRepository.applyRegionalTierList(
            "CHINA", mapOf(id to "S"), mapOf(id to aggregate),
            roleStats = mapOf(id to laneStats), checkedAt = 10L,
            snapshotKey = "CHINA:1"
        )
        WildRiftRepository.selectMetaRegion("CHINA")
        val current = WildRiftRepository.champions.first { it.id == champion.id }
        assertEquals("S", tierForLane(current, LaneRole.SUPPORT, "CHINA"))
        assertEquals("B", tierForLane(current, LaneRole.MID, "CHINA"))
        assertEquals(LaneRole.SUPPORT, tierDisplayedStats(current, null, "CHINA").role)
        assertEquals(56.0, tierDisplayedStats(current, LaneRole.SUPPORT, "CHINA").win, .001)

        WildRiftRepository.applyRegionalTierList(
            "CHINA", mapOf(id to "C"), mapOf(id to aggregate),
            roleStats = mapOf(id to mapOf(LaneRole.SUPPORT to laneStats[LaneRole.SUPPORT]!!)),
            checkedAt = 20L, snapshotKey = "CHINA:2"
        )
        WildRiftRepository.selectChinaEloGroup("2")
        assertEquals("C", WildRiftRepository.champions.first { it.id == champion.id }.tier)
        WildRiftRepository.selectMetaRegion("GLOBAL")
    }

    @Test fun `China keeps tier movement when the published bracket changes`() {
        val champion = WildRiftRepository.baseChampionsList.first { it.id == "ahri" }
        val id = RegionalTierParser.canonical(champion.id)
        WildRiftRepository.applyRegionalTierList(
            MetaRegion.CHINA,
            mapOf(id to "A"),
            mapOf(id to ChampionMetaStats(51.0, 3.0, 1.0)),
            checkedAt = 10L
        )
        WildRiftRepository.applyRegionalTierList(
            MetaRegion.CHINA,
            mapOf(id to "S+"),
            mapOf(id to ChampionMetaStats(54.0, 4.0, 1.2)),
            previousTiers = mapOf(id to "A"),
            checkedAt = 20L
        )
        WildRiftRepository.selectMetaRegion(MetaRegion.CHINA)
        assertEquals(2, WildRiftRepository.champions.first { it.id == "ahri" }.tierMovement)
        WildRiftRepository.selectMetaRegion(MetaRegion.DEFAULT)
    }
    @Test fun `page parser extracts categories rather than inventing match statistics`() {
        val html = """<div class="tier splus"><a href="/guide/syndra" class="ico-holder" data-role="Mid">Syndra</a>
            </div><div class="tier s"><a href="/guide/garen" class="ico-holder">Garen</a>
            </div><div class="tier b"><a href="/guide/syndra" class="ico-holder">Syndra</a></div>"""
        assertEquals(mapOf("syndra" to "S+", "garen" to "S"), RegionalTierParser.parse(html))
        assertTrue(RegionalTierParser.parse("<html>Service unavailable</html>").isEmpty())
    }
    @Test fun `global categories preserve every catalog percentage instead of synthesizing statistics`() {
        val baseline = WildRiftRepository.baseChampionsList
        val tiers = baseline.associate { RegionalTierParser.canonical(it.id) to "S+" }
        WildRiftRepository.applyRegionalTierList("GLOBAL", tiers)
        val updated = WildRiftRepository.regionalSnapshot("GLOBAL")
        assertEquals(baseline.size, updated.size)
        baseline.zip(updated).forEach { (before, after) ->
            assertEquals(before.id, after.id)
            assertEquals("S+", after.tier)
            assertFalse(after.hasRegionalStats)
            assertEquals(before.winrate, after.winrate, 0.0)
            assertEquals(before.pickRate, after.pickRate, 0.0)
            assertEquals(before.banRate, after.banRate, 0.0)
        }
    }
    @Test fun `missing catalog percentages stay missing after category synchronization`() {
        val fixtureContext = Mockito.mock(android.content.Context::class.java)
        val fixtureResources = Mockito.mock(android.content.res.Resources::class.java)
        Mockito.`when`(fixtureContext.resources).thenReturn(fixtureResources)
        Mockito.`when`(fixtureResources.openRawResource(R.raw.champions_part1)).thenReturn(
            """[{"id":"fixture","name":"Fixture","winrate":0.0,"pickRate":0.0,"banRate":0.0}]""".byteInputStream())
        Mockito.`when`(fixtureResources.openRawResource(R.raw.champions_part2)).thenReturn("[]".byteInputStream())
        try {
            WildRiftRepository.initChampions(fixtureContext, forceReload = true)
            assertEquals("fixture", WildRiftRepository.champions.single().id)
            WildRiftRepository.applyRegionalTierList("GLOBAL", mapOf("fixture" to "S+"))
            val champion = WildRiftRepository.champions.single()
            assertEquals("S+", champion.tier)
            assertFalse(champion.hasRegionalStats)
            assertEquals(0.0, champion.winrate, 0.0)
            assertEquals(0.0, champion.pickRate, 0.0)
            assertEquals(0.0, champion.banRate, 0.0)
        } finally {
            WildRiftRepository.initChampions(context, forceReload = true)
        }
    }

    @Test fun `new rate snapshot replaces old win pick and ban values`() {
        val champion = WildRiftRepository.baseChampionsList.first()
        val id = RegionalTierParser.canonical(champion.id)
        val first = ChampionMetaStats(winRate = 51.2, pickRate = 3.4, banRate = 2.1)
        val second = ChampionMetaStats(winRate = 54.7, pickRate = 7.9, banRate = 8.6)

        WildRiftRepository.applyRegionalTierList("GLOBAL", mapOf(id to "A"), mapOf(id to first))
        val firstVisible = WildRiftRepository.champions.first { it.id == champion.id }
        assertTrue(firstVisible.hasRegionalStats)
        assertEquals(51.2, firstVisible.winrate, 0.001)
        assertEquals(3.4, firstVisible.pickRate, 0.001)
        assertEquals(2.1, firstVisible.banRate, 0.001)

        WildRiftRepository.applyRegionalTierList(
            "GLOBAL",
            mapOf(id to "S"),
            mapOf(id to second),
            previousStats = mapOf(id to first),
            checkedAt = 200_000_000L,
            history = mapOf(id to listOf(com.example.data.sync.ObservedRate(
                200_000_000L - 24 * 60 * 60_000L, first.winRate!!, first.pickRate, first.banRate)))
        )
        val secondVisible = WildRiftRepository.champions.first { it.id == champion.id }
        assertEquals("S", secondVisible.tier)
        assertEquals(54.7, secondVisible.winrate, 0.001)
        assertEquals(7.9, secondVisible.pickRate, 0.001)
        assertEquals(8.6, secondVisible.banRate, 0.001)
        assertEquals(3.5, secondVisible.winrateDelta, 0.001)
        assertEquals(4.5, secondVisible.pickRateDelta, 0.001)
        assertEquals(6.5, secondVisible.banRateDelta, 0.001)
    }
    @Test fun `WrTrueMeta server regions stay separate and require only published win rate`() {
        assertEquals("NA", MetaRegion.normalize("NA"))
        assertEquals("EU", MetaRegion.normalize("Europe"))
        assertEquals("SEA", MetaRegion.normalize("Southeast Asia"))
        assertTrue(MetaRegion.acceptsWinRateOnly("NA"))
        assertFalse(MetaRegion.acceptsWinRateOnly("GLOBAL"))
        assertEquals("50.00%", com.example.util.regionalPercent(WildRiftRepository.champions.first().copy(hasRegionalStats = false), 50.0))
    }

    @Test fun `catalog baselines are not presented as current published statistics`() {
        val baseline = WildRiftRepository.champions.first().copy(
            tier = "A", hasRegionalStats = false, statsCheckedAt = 0L, winrate = 50.0
        )
        assertEquals("—", com.example.util.championStatPercent(baseline, baseline.winrate, "wr"))
        val current = baseline.copy(hasRegionalStats = true, statsCheckedAt = 1L)
        assertEquals("50.00%", com.example.util.championStatPercent(current, current.winrate, "wr"))
    }

    @Test fun `a rate removed from the current snapshot is no longer marked as fresh`() {
        val champion = WildRiftRepository.baseChampionsList.first()
        val id = RegionalTierParser.canonical(champion.id)
        val old = ChampionMetaStats(winRate = 52.0, pickRate = 4.0, banRate = 3.0)
        WildRiftRepository.applyRegionalTierList("GLOBAL", mapOf(id to "A"), mapOf(id to old), checkedAt = 1_000L)
        assertTrue(WildRiftRepository.champions.first { it.id == champion.id }.hasRegionalStats)

        val checkedAt = 200_000_000L
        WildRiftRepository.applyRegionalTierList("GLOBAL", mapOf(id to "A"), emptyMap(),
            previousStats = mapOf(id to old), checkedAt = checkedAt,
            history = mapOf(id to listOf(com.example.data.sync.ObservedRate(
                checkedAt - 24 * 60 * 60_000L, 52.0, 4.0, 3.0))))
        val removed = WildRiftRepository.champions.first { it.id == champion.id }
        assertFalse(removed.hasRegionalStats)
        assertEquals(0L, removed.statsCheckedAt)
        assertFalse(removed.has24hComparison)
        assertEquals("—", com.example.util.championStatPercent(removed, removed.winrate, "wr"))
    }

    @Test fun `tier cards and details match for every published lane in the complete roster`() {
        assertEquals(143, WildRiftRepository.champions.size)
        WildRiftRepository.champions.forEach { champion ->
            publishedChampionRoles(champion).forEach { role ->
                val card = tierDisplayedStats(champion, role)
                val detail = ChampionRoleAdapter.getProfile(champion, role)
                assertEquals("${champion.id} ${role.name} win", detail.winrate, card.win, 0.001)
                assertEquals("${champion.id} ${role.name} pick", detail.pickRate, card.pick, 0.001)
                assertEquals("${champion.id} ${role.name} ban", detail.banRate, card.ban, 0.001)
            }

            val defaultCard = tierDisplayedStats(champion, null)
            val defaultDetail = ChampionRoleAdapter.getProfile(champion, champion.primaryRole)
            assertEquals("${champion.id} default win", defaultDetail.winrate, defaultCard.win, 0.001)
            assertEquals("${champion.id} default pick", defaultDetail.pickRate, defaultCard.pick, 0.001)
            assertEquals("${champion.id} default ban", defaultDetail.banRate, defaultCard.ban, 0.001)
        }
    }
}
