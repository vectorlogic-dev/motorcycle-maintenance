package com.motocare.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.motocare.app.ui.records.RecordsHubScreen
import com.motocare.app.ui.settings.SettingsActions
import com.motocare.app.ui.settings.SettingsContent
import com.motocare.app.ui.settings.SettingsUiState
import com.motocare.app.ui.components.MotoCareDateField
import com.motocare.app.ui.components.MotoCareNoMotorcycleState
import com.motocare.app.data.local.entity.MaintenanceScheduleEntity
import com.motocare.app.data.local.entity.FuelEntryEntity
import com.motocare.app.domain.model.MaintenanceAssessment
import com.motocare.app.domain.model.MaintenanceStatus
import com.motocare.app.domain.usecase.FuelEconomyCalculator
import com.motocare.app.ui.dashboard.ScheduleRow
import com.motocare.app.ui.fuel.AddFuelDialog
import com.motocare.app.ui.fuel.FuelEntryCard
import com.motocare.app.ui.expense.ParkingCatchUpDialog
import com.motocare.app.ui.maintenance.MaintenanceCard
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CriticalScreensTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun parkingCatchUp_reviewsSelectedDatesBeforeSaving() {
        var saved = emptySet<LocalDate>()
        var rate = 0L
        compose.setContent {
            MaterialTheme {
                ParkingCatchUpDialog(
                    bikeName = "Daily", defaultRate = 3_500, existing = emptySet(), estimates = emptyList(),
                    saving = false, onDismiss = {},
                    onBatch = { dates, amount, _ -> saved = dates; rate = amount },
                    onEstimate = { _, _, _ -> },
                )
            }
        }
        compose.onNodeWithText("Review dates").assertIsNotEnabled()
        compose.onNodeWithText("Select weekdays in range").performScrollTo().performClick()
        compose.onNodeWithText("Review dates").performClick()
        compose.onNodeWithText("Save dates").assertIsDisplayed()
        assertEquals(emptySet<LocalDate>(), saved)
        compose.onNodeWithText("Save dates").performClick()
        assertEquals(3_500L, rate)
        assertEquals(true, saved.isNotEmpty() && saved.all { it.dayOfWeek.value <= 5 })
    }

    @Test
    fun fuelHistory_distinguishesTankEconomyFromRunningAverage() {
        val first = FuelEntryEntity(
            id = 1, motorcycleId = 1, dateEpochDay = 20_000, odometerKm = 1_000,
            litres = 2.0, pricePerLitreCentavos = 6_000, totalCostCentavos = 12_000, fullTank = true,
        )
        val second = first.copy(id = 2, dateEpochDay = 20_001, odometerKm = 1_100)
        val third = first.copy(id = 3, dateEpochDay = 20_002, odometerKm = 1_160)
        val summary = FuelEconomyCalculator().calculate(listOf(first, second, third))
        compose.setContent {
            MaterialTheme {
                FuelEntryCard(third, summary.economyByEntryId.getValue(third.id), onEdit = {}, onDelete = {})
            }
        }

        compose.onNodeWithText("Tank economy ${"%.1f km/L".format(30.0)}").assertIsDisplayed()
        compose.onNodeWithText("Average so far ${"%.1f km/L".format(40.0)}").assertIsDisplayed()
    }

    @Test
    fun addFuel_requiresTankLevelAndSavesPartialFill() {
        var savedFullTank: Boolean? = null
        compose.setContent {
            MaterialTheme {
                AddFuelDialog(existing = null, currentKm = 1_000, defaultPrice = 60.0, onDismiss = {}) {
                    savedFullTank = it.fullTank
                }
            }
        }

        compose.onNode(hasSetTextAction() and hasText("Litres")).performTextInput("1.5")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithText("Partial fill").performScrollTo().performClick()
        compose.onNodeWithText("Save").performClick()
        assertEquals(false, savedFullTank)
    }

    @Test
    fun recordsHub_exposesCriticalToolsAndRoutesReports() {
        var route = ""
        compose.setContent {
            MaterialTheme {
                RecordsHubScreen(
                    contentPadding = PaddingValues(),
                    onCoverage = {},
                    onDocuments = {},
                    onProblems = {},
                    onBackup = {},
                    onReports = { route = "reports" },
                )
            }
        }

        compose.onNodeWithText("Records & tools").assertIsDisplayed()
        compose.onNodeWithText("Reports").performClick()
        assertEquals("reports", route)
        compose.onNodeWithText("Backup & export").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun noMotorcycleState_routesToGarage() {
        var openedGarage = false
        compose.setContent {
            MaterialTheme {
                MotoCareNoMotorcycleState(onAddMotorcycle = { openedGarage = true })
            }
        }

        compose.onNodeWithText("No motorcycle yet").assertIsDisplayed()
        compose.onNodeWithText("Add motorcycle").performClick()
        assertEquals(true, openedGarage)
    }

    @Test
    fun maintenanceCard_routesCompletedWorkWithScheduleId() {
        var scheduleId = 0L
        compose.setContent {
            MaterialTheme {
                MaintenanceCard(
                    row = ScheduleRow(
                        schedule = MaintenanceScheduleEntity(
                            id = 27,
                            motorcycleId = 1,
                            name = "Engine oil change",
                            intervalKm = 3_000,
                        ),
                        assessment = MaintenanceAssessment(
                            status = MaintenanceStatus.GOOD,
                            remainingKm = 2_000,
                            remainingDays = null,
                            overdueByDistance = false,
                            overdueByTime = false,
                        ),
                    ),
                    onEdit = {},
                    onDeactivate = {},
                    onRecordService = { scheduleId = 27 },
                )
            }
        }

        compose.onNodeWithText("Record service").performClick()
        assertEquals(27L, scheduleId)
    }

    @Test
    fun settings_exposesPreferencesAndChangesTheme() {
        var theme = ""
        compose.setContent {
            MaterialTheme {
                SettingsContent(
                    state = SettingsUiState(),
                    contentPadding = PaddingValues(),
                    versionName = "test",
                    onBackup = {},
                    actions = SettingsActions(setTheme = { theme = it }),
                )
            }
        }

        compose.onNodeWithText("Settings").assertIsDisplayed()
        compose.onNodeWithText("Dark").performClick()
        assertEquals("DARK", theme)
    }

    @Test
    fun dateField_opensCalendarPicker() {
        compose.setContent {
            MaterialTheme {
                MotoCareDateField(
                    date = LocalDate.of(2026, 7, 16),
                    onDateSelected = {},
                    label = "Reading date",
                )
            }
        }

        compose.onNodeWithContentDescription("Reading date, 16/07/2026. Choose date").performClick()
        compose.onNodeWithText("OK").assertIsDisplayed()
    }
}
