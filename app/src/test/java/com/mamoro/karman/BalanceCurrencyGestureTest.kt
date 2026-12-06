package com.mamoro.karman

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalFoundationApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BalanceCurrencyGestureTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var pager: PagerState
    private lateinit var currencies: LazyListState

    private fun screen(width: Dp = 240.dp, base: Long = 12345678900L) {
        compose.setContent {
            KarmanTheme("DARK", "FAST") {
                pager = rememberPagerState(initialPage = 1, pageCount = { 3 })
                currencies = rememberLazyListState()
                HorizontalPager(pager, Modifier.size(width, 400.dp)) { page ->
                    Column(Modifier.fillMaxSize()) {
                        if (page == 1) BalanceCurrencySelector(Snapshot(), base, {},
                            Modifier.fillMaxWidth(), currencies)
                        Box(Modifier.fillMaxWidth().weight(1f).testTag("page-body-$page")) {
                            Text("Page $page")
                        }
                    }
                }
            }
        }
    }

    @Test fun dragAndFlingAtEitherCurrencyEdgeNeverMoveThePage() {
        screen()
        val strip = compose.onNodeWithTag("balance-currencies")
        strip.performTouchInput { swipeRight(durationMillis = 400) }
        compose.runOnIdle {
            assertEquals(1, pager.currentPage)
            assertEquals(0f, pager.currentPageOffsetFraction, .001f)
            assertFalse(currencies.canScrollBackward)
        }
        strip.performScrollToIndex(3)
        compose.runOnIdle {
            assertTrue(currencies.canScrollBackward)
            assertFalse(currencies.canScrollForward)
        }
        repeat(2) { strip.performTouchInput { swipeLeft(durationMillis = 100) } }
        compose.runOnIdle {
            assertEquals(1, pager.currentPage)
            assertEquals(0f, pager.currentPageOffsetFraction, .001f)
        }
        strip.performScrollToIndex(0)
        repeat(2) { strip.performTouchInput { swipeRight(durationMillis = 100) } }
        compose.runOnIdle {
            assertEquals(1, pager.currentPage)
            assertEquals(0f, pager.currentPageOffsetFraction, .001f)
        }
    }

    @Test fun swipingOutsideTheCurrencyStripStillChangesTabs() {
        screen()
        compose.onNodeWithTag("page-body-1").performTouchInput { swipeLeft() }
        compose.runOnIdle { assertEquals(2, pager.currentPage) }
    }

    @Test fun currencyGesturesStayLocalEvenWhenAllCurrenciesFitOnScreen() {
        screen(width = 400.dp, base = 0L)
        compose.runOnIdle {
            assertFalse(currencies.canScrollForward)
            assertFalse(currencies.canScrollBackward)
        }
        val strip = compose.onNodeWithTag("balance-currencies")
        strip.performTouchInput { swipeLeft() }
        strip.performTouchInput { swipeRight() }
        compose.runOnIdle {
            assertEquals(1, pager.currentPage)
            assertEquals(0f, pager.currentPageOffsetFraction, .001f)
        }
    }
}
