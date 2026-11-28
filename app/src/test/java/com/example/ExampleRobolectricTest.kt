package com.example

import android.app.NotificationManager
import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.example.call.CallNotificationManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun appName_matchesBrandWithoutBengaliLetters() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Mamun Talk", appName)
        assertFalse(appName.contains(Regex("[\\u0980-\\u09FF]")))
    }

    @Test
    fun bengaliResources_preserveEnglishAppNameAndLocalizeCopy() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val bnConfig = Configuration(baseContext.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("bn"))
        }
        val bnContext = baseContext.createConfigurationContext(bnConfig)

        assertEquals("Mamun Talk", bnContext.getString(R.string.app_name))
        assertTrue(bnContext.getString(R.string.channel_incoming_calls).contains(Regex("[\\u0980-\\u09FF]")))
    }

    @Test
    fun firestoreDatabaseId_isProvisionedNamedDatabase() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbId = context.getString(R.string.firestore_database_id)
        assertTrue(dbId.isNotBlank())
        assertTrue(dbId.contains("mamuntal"))
    }

    @Test
    fun callNotificationManager_createsIncomingAndOngoingChannels() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        CallNotificationManager.ensureChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        assertNotNull(manager.getNotificationChannel(CallNotificationManager.CHANNEL_INCOMING_CALLS))
        assertNotNull(manager.getNotificationChannel(CallNotificationManager.CHANNEL_ACTIVE_CALLS))
        assertNotNull(manager.getNotificationChannel(CallNotificationManager.CHANNEL_MESSAGES))
    }
}
