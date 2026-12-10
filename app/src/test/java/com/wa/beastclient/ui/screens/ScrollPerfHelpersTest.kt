package com.wa.beastclient.ui.screens

import com.wa.beastclient.domain.appearance.HomeNavStyle
import com.wa.beastclient.ui.components.formatChatListTime
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrollPerfHelpersTest {

    @Test
    fun liveChatBackdropOnlyRecordsWhenOverlayOrRecorderNeedsIt() {
        assertFalse(
            shouldRecordLiveChatBackdrop(
                classicFlatLook = false,
                actionMenuOpen = false,
                isRecordingVoice = false
            )
        )
        assertTrue(
            shouldRecordLiveChatBackdrop(
                classicFlatLook = false,
                actionMenuOpen = true,
                isRecordingVoice = false
            )
        )
        assertTrue(
            shouldRecordLiveChatBackdrop(
                classicFlatLook = false,
                actionMenuOpen = false,
                isRecordingVoice = true
            )
        )
        assertFalse(
            shouldRecordLiveChatBackdrop(
                classicFlatLook = true,
                actionMenuOpen = true,
                isRecordingVoice = true
            )
        )
    }

    @Test
    fun liveHomeBackdropSkipsRecordingForDefaultMaterialPillAtRest() {
        assertFalse(
            shouldRecordLiveHomeBackdrop(
                classicFlatLook = false,
                navBarStyle = HomeNavStyle.FLOATING_PILL,
                archivedScreenOpen = false,
                settingsScreenOpen = false,
                hasAnySelection = false,
                peekActive = false
            )
        )
        assertFalse(
            shouldRecordLiveHomeBackdrop(
                classicFlatLook = false,
                navBarStyle = HomeNavStyle.DOCKED_BAR,
                archivedScreenOpen = false,
                settingsScreenOpen = false,
                hasAnySelection = false,
                peekActive = false
            )
        )
        assertTrue(
            shouldRecordLiveHomeBackdrop(
                classicFlatLook = false,
                navBarStyle = HomeNavStyle.LIQUID_GLASS,
                archivedScreenOpen = false,
                settingsScreenOpen = false,
                hasAnySelection = false,
                peekActive = false
            )
        )
        assertTrue(
            shouldRecordLiveHomeBackdrop(
                classicFlatLook = false,
                navBarStyle = HomeNavStyle.FLOATING_PILL,
                archivedScreenOpen = false,
                settingsScreenOpen = false,
                hasAnySelection = true,
                peekActive = false
            )
        )
        assertTrue(
            shouldRecordLiveHomeBackdrop(
                classicFlatLook = false,
                navBarStyle = HomeNavStyle.FLOATING_PILL,
                archivedScreenOpen = false,
                settingsScreenOpen = false,
                hasAnySelection = false,
                peekActive = true
            )
        )
        assertTrue(
            shouldRecordLiveHomeBackdrop(
                classicFlatLook = false,
                navBarStyle = HomeNavStyle.FLOATING_PILL,
                archivedScreenOpen = true,
                settingsScreenOpen = false,
                hasAnySelection = false,
                peekActive = false
            )
        )
        assertFalse(
            shouldRecordLiveHomeBackdrop(
                classicFlatLook = true,
                navBarStyle = HomeNavStyle.LIQUID_GLASS,
                archivedScreenOpen = true,
                settingsScreenOpen = true,
                hasAnySelection = true,
                peekActive = true
            )
        )
    }

    @Test
    fun formatChatDateHeaderMatchesTodayYesterdayAndOlderDates() {
        val nowCal = Calendar.getInstance(TimeZone.getDefault()).apply {
            set(2026, Calendar.JUNE, 15, 14, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = nowCal.timeInMillis

        val sameDayMs = (nowCal.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 1) }.timeInMillis
        val yesterdayMs = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }.timeInMillis
        val olderCal = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -10) }

        assertEquals("Today", formatChatDateHeader(sameDayMs, nowMs = nowMs))
        assertEquals("Yesterday", formatChatDateHeader(yesterdayMs, nowMs = nowMs))
        val olderFormatted = formatChatDateHeader(olderCal.timeInMillis, nowMs = nowMs)
        assertTrue("Expected formatted date for older message, got '$olderFormatted'", olderFormatted.contains("2026"))
    }

    @Test
    fun formatChatListTimeHandlesTodayYesterdayPastWeekAndOlder() {
        val nowCal = Calendar.getInstance(TimeZone.getDefault()).apply {
            set(2026, Calendar.JUNE, 15, 14, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = nowCal.timeInMillis

        val todayMs = (nowCal.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 9) }.timeInMillis
        val yesterdayMs = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }.timeInMillis
        val threeDaysAgoMs = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -3) }.timeInMillis
        val twoWeeksAgoMs = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -14) }.timeInMillis

        val todayStr = formatChatListTime(todayMs, nowMs = nowMs, includeSeconds = false, use24Hour = true)
        assertTrue("Expected clock time for today, got '$todayStr'", todayStr.contains(":"))
        assertEquals("Yesterday", formatChatListTime(yesterdayMs, nowMs = nowMs, includeSeconds = false, use24Hour = true))
        val weekStr = formatChatListTime(threeDaysAgoMs, nowMs = nowMs, includeSeconds = false, use24Hour = true)
        assertTrue("Expected weekday name, got '$weekStr'", weekStr.isNotBlank() && weekStr != "Yesterday")
        val oldStr = formatChatListTime(twoWeeksAgoMs, nowMs = nowMs, includeSeconds = false, use24Hour = true)
        assertTrue("Expected short date for > 7 days ago, got '$oldStr'", oldStr.any { it.isDigit() })
    }
}
