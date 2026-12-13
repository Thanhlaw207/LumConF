package com.example.quanlysanbong

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SanNhaOwnerNavigationTest {
    @Test
    fun homeAndScheduleTabsOpenDistinctScreens() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val activity=instrumentation.startActivitySync(
            Intent(instrumentation.targetContext,SanNhaActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as SanNhaActivity
        val previousAccount=activity.store.account
        activity.store.account="0909000001"
        try {
            instrumentation.runOnMainSync {
                activity.ownerRole=true
                activity.go("owner_home",true)
                assertTrue(hasText(activity.content,"Trang chủ"))
                assertTrue(hasText(activity.content,"Quản lý nhanh"))
                assertFalse(hasText(activity.content,"Lịch đặt sân"))

                activity.navigation.getChildAt(1).performClick()
                assertEquals("owner_schedule",activity.screen)
                assertTrue(hasText(activity.content,"Lịch đặt sân"))
                assertFalse(hasText(activity.content,"Quản lý nhanh"))

                activity.navigation.getChildAt(0).performClick()
                assertEquals("owner_home",activity.screen)
                assertTrue(hasText(activity.content,"Quản lý nhanh"))
                assertTrue(activity.history.isEmpty())

                activity.navigation.getChildAt(1).performClick()
                activity.back()
                assertEquals("owner_home",activity.screen)
            }
        } finally {
            instrumentation.runOnMainSync { activity.store.account=previousAccount; activity.finish() }
        }
    }

    private fun hasText(view: View, expected: String): Boolean = when(view) {
        is TextView -> view.text.toString()==expected
        is ViewGroup -> (0 until view.childCount).any { hasText(view.getChildAt(it),expected) }
        else -> false
    }
}
