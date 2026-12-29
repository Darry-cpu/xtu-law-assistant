package com.xtulaw.assistant.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliPaiPullToRefreshMathTest {

    @Test
    fun rubberBandDistance_monotonicAndBounded() {
        assertEquals(0f, rubberBandDistance(0f, 120f), 0.001f)
        assertEquals(0f, rubberBandDistance(-20f, 120f), 0.001f)
        val d1 = rubberBandDistance(50f, 120f, 0.55f)
        val d2 = rubberBandDistance(150f, 120f, 0.55f)
        val d3 = rubberBandDistance(1000f, 120f, 0.55f)
        assertTrue(d1 > 0f)
        assertTrue(d2 > d1)
        assertTrue(d3 > d2)
        assertTrue(d3 < 120f)
    }

    @Test
    fun pullContentOffset_smoothDuringDragAndRestsWhenRefreshing() {
        assertEquals(0f, resolvePullContentOffsetDp(0f, isRefreshing = false, showingCompleted = false), 0.001f)
        val atThreshold = resolvePullContentOffsetDp(1f, isRefreshing = false, showingCompleted = false)
        val overPull = resolvePullContentOffsetDp(1.8f, isRefreshing = false, showingCompleted = false)
        assertTrue(atThreshold in 55f..70f)
        assertTrue(overPull > atThreshold && overPull < 132f)
        assertEquals(58f, resolvePullContentOffsetDp(0f, isRefreshing = true, showingCompleted = false), 0.001f)
        assertEquals(54f, resolvePullContentOffsetDp(0f, isRefreshing = false, showingCompleted = true), 0.001f)
    }

    @Test
    fun pullArcSweep_growsContinuouslyAndAsymptotesAboveThreshold() {
        assertEquals(0f, resolvePullArcSweepDegrees(0f, isRefreshing = false), 0.001f)
        assertEquals(140f, resolvePullArcSweepDegrees(0.5f, isRefreshing = false), 0.01f)
        assertEquals(280f, resolvePullArcSweepDegrees(1f, isRefreshing = false), 0.01f)
        val over = resolvePullArcSweepDegrees(2f, isRefreshing = false)
        assertTrue(over > 280f && over < 305f)
        assertEquals(270f, resolvePullArcSweepDegrees(0f, isRefreshing = true), 0.001f)
    }

    @Test
    fun indicatorTranslation_centersWithinOpenedGap() {
        assertEquals(-36f, resolvePullIndicatorTranslationYPx(0f, 36f, 8f), 0.01f)
        val centered = resolvePullIndicatorTranslationYPx(60f, 36f, 8f)
        assertEquals(12f, centered, 0.01f)
    }
}
