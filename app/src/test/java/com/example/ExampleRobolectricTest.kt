package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppPreferences
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `app name matches GHbuilder`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("GHbuilder", appName)
  }

  @Test
  fun `splash cooldown skips within 2_5 hours and re_enables after`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefs = AppPreferences(context)
    val startMs = 1_700_000_000_000L

    assertTrue(prefs.shouldShowSplash(startMs))
    prefs.markSplashShown(startMs)

    // 1 hour later -> skip splash
    assertFalse(prefs.shouldShowSplash(startMs + 60L * 60L * 1000L))

    // 2.5 hours later -> show splash again
    assertTrue(prefs.shouldShowSplash(startMs + AppPreferences.SPLASH_COOLDOWN_MS))
  }

  @Test
  fun `allowed host is strictly ghbuilder web app`() {
    assertEquals("ghbuilder.web.app", MainViewModel.ALLOWED_HOST)
    assertEquals("https://ghbuilder.web.app", MainViewModel.MAIN_WEBSITE_URL)
  }

  @Test
  fun `download folder uri persists and clears cleanly`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefs = AppPreferences(context)

    assertEquals(null, prefs.getDownloadFolderUri())
    val customUri = "content://com.android.externalstorage.documents/tree/primary%3AGHDownloads"
    prefs.setDownloadFolderUri(customUri)
    assertEquals(customUri, prefs.getDownloadFolderUri())

    prefs.setDownloadFolderUri(null)
    assertEquals(null, prefs.getDownloadFolderUri())
  }
}
