package com.recipebook

import android.content.Intent
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import com.recipebook.ui.ImportStatus
import com.recipebook.ui.ImportViewModel
import com.recipebook.ui.RecipeViewModel
import com.recipebook.ui.AutomaticStage
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/** Android Activity boundary regression; not a physical Share Sheet/visual UI test. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class ShareIntentTest {
    @Test fun `cold share accepts caption with one URL and removes retained payload`() {
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "My recipe https://youtu.be/abcdefghijk")
        val controller = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
        try {
            shadowOf(Looper.getMainLooper()).idle()
            val vm = ViewModelProvider(controller.get())[ImportViewModel::class.java]
            assertTrue(vm.state.value.status is ImportStatus.Validated)
            assertEquals("https://youtu.be/abcdefghijk", vm.state.value.input)
            assertFalse(controller.get().intent.hasExtra(Intent.EXTRA_TEXT))
            val catalog = ViewModelProvider(controller.get())[RecipeViewModel::class.java]
            assertEquals(AutomaticStage.FAILED, catalog.state.value.automatic.stage)
            assertTrue(catalog.state.value.automatic.issue!!.code in setOf("service_not_configured", "service_auth_required"))
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun `warm share revalidates input and rejects lookalike host`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            controller.newIntent(Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "https://youtube.com.evil.test/watch?v=abcdefghijk"))
            shadowOf(Looper.getMainLooper()).idle()
            val vm = ViewModelProvider(controller.get())[ImportViewModel::class.java]
            assertTrue(vm.state.value.status is ImportStatus.Error)
            assertEquals("invalid_url", ViewModelProvider(controller.get())[RecipeViewModel::class.java].state.value.automatic.issue!!.code)
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun `missing shared text displays error rather than creating recipe`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java, Intent(Intent.ACTION_SEND).setType("text/plain")).setup()
        try {
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(ViewModelProvider(controller.get())[ImportViewModel::class.java].state.value.status is ImportStatus.Error)
        } finally { controller.pause().stop().destroy() }
    }
}
