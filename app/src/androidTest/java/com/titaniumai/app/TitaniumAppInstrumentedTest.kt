package com.titaniumai.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.titaniumai.app.data.ApiFormat
import com.titaniumai.app.data.KeystoreVault
import com.titaniumai.app.data.ModelApiBinding
import com.titaniumai.app.data.ProviderId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TitaniumAppInstrumentedTest {

    @get:Rule
    val activityRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainActivityLaunchesComposeTreeWithoutCrash() {
        activityRule.waitForIdle()
        assertTrue(activityRule.activity.window != null)
    }

    @Test
    fun keystoreVaultRoundTripsEncryptedPoolAndModelBinding() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vault = KeystoreVault(context)
        val provider = ProviderId.CUSTOM
        val testModelKey = "CUSTOM:instrumented-smoke-model"

        try {
            val added = vault.addApiKeyToPool(provider, "SmokeKey", "sk-instrumented-1234")
            assertTrue(added != null)
            val pool = vault.getApiKeyPool(provider)
            assertTrue(pool.any { it.apiKey == "sk-instrumented-1234" && it.label == "SmokeKey" })

            val binding = ModelApiBinding(
                modelUniqueKey = testModelKey,
                customBaseUrl = "https://proxy.example.com/v1",
                customApiKey = "sk-override-5678",
                customFormat = ApiFormat.OPENAI_COMPAT,
                label = "SmokeBinding"
            )
            vault.saveModelApiBinding(binding)
            val loaded = vault.getModelApiBinding(testModelKey)
            assertEquals("sk-override-5678", loaded?.customApiKey)
            assertEquals("https://proxy.example.com/v1", loaded?.customBaseUrl)
            assertEquals(ApiFormat.OPENAI_COMPAT, loaded?.customFormat)
        } finally {
            vault.saveApiKeyPool(provider, emptyList())
            vault.deleteModelApiBinding(testModelKey)
        }
    }
}
