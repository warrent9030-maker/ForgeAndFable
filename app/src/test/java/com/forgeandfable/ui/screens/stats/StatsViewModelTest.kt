package com.forgeandfable.ui.screens.stats

import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.dao.ListeningSessionDao
import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.ListeningSessionEntity
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.repository.LibraryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModelTest {

    private val main = StandardTestDispatcher()
    private val items = MutableStateFlow<List<LibraryWithProgress>>(emptyList())
    private val settings = MutableStateFlow<UserSettingsEntity?>(UserSettingsEntity())
    private val sessions = MutableStateFlow<List<ListeningSessionEntity>>(emptyList())
    private lateinit var viewModel: StatsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(main)
        val libraryRepository = mock<LibraryRepository>()
        `when`(libraryRepository.observeAll()).thenReturn(items)
        val userSettingsDao = mock<UserSettingsDao>()
        `when`(userSettingsDao.observe()).thenReturn(settings)
        val listeningSessionDao = mock<ListeningSessionDao>()
        `when`(listeningSessionDao.observeAll()).thenReturn(sessions)
        viewModel = StatsViewModel(
            libraryRepository = libraryRepository,
            userSettingsDao = userSettingsDao,
            listeningSessionDao = listeningSessionDao,
        )
    }

    @After
    fun tearDown() {
        if (::viewModel.isInitialized) viewModel.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun observesListeningSessionsAndFormatsUnderThreeMinutesAsLessThanPointOne() = runTest(main) {
        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(0L, viewModel.uiState.value.summary.totalListeningMs)

        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        sessions.value = listOf(session(today, hour = 10, durationMs = 120_000L, zone = zone))
        runCurrent()

        val state = viewModel.uiState.value
        assertEquals(120_000L, state.summary.dailyListeningMs)
        assertEquals(120_000L, state.summary.weeklyListeningMs)
        assertEquals(120_000L, state.summary.totalListeningMs)
        assertEquals("<0.1", state.weeklyListeningText)
        assertEquals(
            "<0.1",
            state.badges.first { it.type == StatsBadgeType.Hours }.value,
        )
        assertEquals("Peak: Morning", state.peakListeningText)

        sessions.value = listOf(
            session(today, hour = 10, durationMs = 120_000L, zone = zone),
            session(today, hour = 10, minute = 30, durationMs = 1_800_000L, zone = zone),
        )
        runCurrent()

        val updated = viewModel.uiState.value
        assertEquals(1_920_000L, updated.summary.totalListeningMs)
        assertEquals("0.5", updated.weeklyListeningText)
    }

    @Test
    fun formatHoursEdgeCases() {
        assertEquals("0", viewModel.formatHours(0L))
        assertEquals("0", viewModel.formatHours(-1L))
        assertEquals("<0.1", viewModel.formatHours(1L))
        assertEquals("<0.1", viewModel.formatHours(179_999L))
        assertEquals("0.1", viewModel.formatHours(180_000L))
        assertEquals("1", viewModel.formatHours(3_600_000L))
        assertEquals("1.5", viewModel.formatHours(5_400_000L))
        assertEquals("10", viewModel.formatHours(36_000_000L))
        assertEquals("12.5", viewModel.formatHours(45_000_000L))
    }

    @Test
    fun refreshRecomputesWithFreshZoneAndDate() = runTest(main) {
        val originalTimeZone = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            backgroundScope.launch { viewModel.uiState.collect {} }

            val utcToday = LocalDate.now(ZoneOffset.UTC)
            val aheadZone = ZoneId.of("Pacific/Kiritimati")
            val behindZone = ZoneId.of("Pacific/Pago_Pago")
            val shiftedZone = if (LocalDate.now(aheadZone) != utcToday) aheadZone else behindZone
            val sessionInstant = if (shiftedZone == aheadZone) {
                utcToday.atStartOfDay(ZoneOffset.UTC).toInstant()
            } else {
                utcToday.atTime(12, 0).atZone(ZoneOffset.UTC).toInstant()
            }
            sessions.value = listOf(
                ListeningSessionEntity(
                    libraryItemId = 1L,
                    startedAt = sessionInstant.toEpochMilli(),
                    durationMs = 3_600_000L,
                ),
            )
            runCurrent()
            assertEquals(3_600_000L, viewModel.uiState.value.summary.dailyListeningMs)

            TimeZone.setDefault(TimeZone.getTimeZone(shiftedZone))
            runCurrent()
            assertEquals(3_600_000L, viewModel.uiState.value.summary.dailyListeningMs)

            viewModel.refresh()
            runCurrent()
            assertEquals(0L, viewModel.uiState.value.summary.dailyListeningMs)
        } finally {
            TimeZone.setDefault(originalTimeZone)
        }
    }

    private fun session(
        date: LocalDate,
        hour: Int,
        minute: Int = 0,
        durationMs: Long,
        zone: ZoneId,
    ): ListeningSessionEntity = ListeningSessionEntity(
        libraryItemId = 1L,
        startedAt = date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli(),
        durationMs = durationMs,
    )
}
