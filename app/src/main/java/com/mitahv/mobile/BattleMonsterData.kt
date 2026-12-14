package com.mitahv.mobile

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.mitahv.mobile.data.BattleMonsterDatabase
import com.mitahv.mobile.data.MonsterRecord
import com.mitahv.mobile.data.MonsterTarget
import com.mitahv.mobile.data.monsterTargets
import com.mitahv.mobile.model.BattlePage
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine

/** Rows available for the current targets and whether their database refresh has finished. */
internal data class BattleMonsterLookup(val records: Map<Int, MonsterRecord>, val settled: Boolean)

/** Shares the current world and roster lookup between battle rendering and automatic decisions. */
internal class BattleMonsterData(private val database: BattleMonsterDatabase) {
    private data class Roster(val world: String, val targets: List<MonsterTarget>)
    private data class Result(val roster: Roster, val revision: Long, val lookup: BattleMonsterLookup)
    private var result by mutableStateOf<Result?>(null)

    /** Observes the latest [page] and completed scans. Publishes cached rows while refreshing, then the final result.
     * Returns Unit when cancelled. Callers: BattleSessionScreen.
     */
    suspend fun observe(page: () -> BattlePage?) {
        val rosters = snapshotFlow { page()?.takeUnless { it.isComplete }?.let { Roster(it.world.name, it.monsterTargets()) } }
        rosters.combine(database.scanRevision) { roster, revision -> roster to revision }.collectLatest { (roster, revision) ->
            if (roster == null) {
                result = null
                return@collectLatest
            }
            var rows = emptyMap<Int, MonsterRecord>()
            if (roster.targets.isNotEmpty()) {
                database.records(roster.world, roster.targets).collect {
                    rows = it
                    result = Result(roster, revision, BattleMonsterLookup(rows, settled = false))
                }
            }
            result = Result(roster, revision, BattleMonsterLookup(rows, settled = true))
        }
    }

    /** Finds the database result for [page] while its slots, world and scan revision match.
     * Returns the cached or refreshed lookup, or null until one is available.
     * Callers: BattleSessionScreen rendering and RunBattleTurns session provider.
     */
    fun lookupFor(page: BattlePage?): BattleMonsterLookup? {
        val value = result ?: return null
        if (page == null || value.revision != database.scanRevision.value ||
            page.world.name != value.roster.world || page.monsterTargets() != value.roster.targets) return null
        return value.lookup
    }
}
