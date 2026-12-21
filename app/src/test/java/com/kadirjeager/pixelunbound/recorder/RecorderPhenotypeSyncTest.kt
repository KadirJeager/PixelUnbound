package com.kadirjeager.pixelunbound.recorder

import android.content.Intent
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_PHONE
import com.kadirjeager.pixelunbound.PixelUnboundPackages.PACKAGE_NAME_RECORDER
import com.kadirjeager.pixelunbound.recorder.RecorderFlags.FeatureConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecorderPhenotypeSyncTest {

    @Test
    fun `shouldHandlePhenotypeUpdate matches bare and logical recorder package names`() {
        assertTrue(RecorderSyncReceiver.shouldHandlePhenotypeUpdate(PACKAGE_NAME_RECORDER))
        assertTrue(
            RecorderSyncReceiver.shouldHandlePhenotypeUpdate(
                "$PACKAGE_NAME_RECORDER#$PACKAGE_NAME_RECORDER"
            )
        )
        assertTrue(
            RecorderSyncReceiver.shouldHandlePhenotypeUpdate(
                "com.google.android.libraries.consent#$PACKAGE_NAME_RECORDER"
            )
        )
    }

    @Test
    fun `shouldHandlePhenotypeUpdate allows missing or blank package extra`() {
        assertTrue(RecorderSyncReceiver.shouldHandlePhenotypeUpdate(null))
        assertTrue(RecorderSyncReceiver.shouldHandlePhenotypeUpdate(""))
        assertTrue(RecorderSyncReceiver.shouldHandlePhenotypeUpdate("   "))
    }

    @Test
    fun `shouldHandlePhenotypeUpdate rejects unrelated packages`() {
        assertFalse(RecorderSyncReceiver.shouldHandlePhenotypeUpdate(PACKAGE_NAME_PHONE))
        assertFalse(RecorderSyncReceiver.shouldHandlePhenotypeUpdate("com.google.android.gms"))
        assertFalse(
            RecorderSyncReceiver.shouldHandlePhenotypeUpdate(
                "com.google.android.dialer#com.google.android.dialer"
            )
        )
        assertFalse(RecorderSyncReceiver.shouldHandlePhenotypeUpdate("com.google.android.as"))
    }

    @Test
    fun `feature config gating disables sync when all four toggles are off`() {
        val disabled = FeatureConfig(
            transcription = false,
            summarization = false,
            speakerLabels = false,
            clearVoice = false
        )
        assertFalse(disabled.anyEnabled)
        assertFalse(
            RecorderSyncReceiver.shouldTriggerSync(
                Intent.ACTION_BOOT_COMPLETED,
                null,
                disabled
            )
        )
        assertFalse(
            RecorderSyncReceiver.shouldTriggerSync(
                Intent.ACTION_MY_PACKAGE_REPLACED,
                null,
                disabled
            )
        )
        assertFalse(
            RecorderSyncReceiver.shouldTriggerSync(
                RecorderSyncReceiver.ACTION_PHENOTYPE_UPDATE,
                PACKAGE_NAME_RECORDER,
                disabled
            )
        )
        assertFalse(
            RecorderSyncReceiver.shouldTriggerSync(
                RecorderSyncReceiver.ACTION_PHENOTYPE_UPDATE,
                null,
                disabled
            )
        )
    }

    @Test
    fun `feature config gating triggers sync when any single toggle is enabled`() {
        val configs = listOf(
            FeatureConfig(transcription = true),
            FeatureConfig(summarization = true),
            FeatureConfig(speakerLabels = true),
            FeatureConfig(clearVoice = true),
            FeatureConfig(
                transcription = true,
                summarization = true,
                speakerLabels = true,
                clearVoice = true
            )
        )

        for (config in configs) {
            assertTrue(config.anyEnabled)
            assertTrue(
                RecorderSyncReceiver.shouldTriggerSync(
                    Intent.ACTION_BOOT_COMPLETED,
                    null,
                    config
                )
            )
            assertTrue(
                RecorderSyncReceiver.shouldTriggerSync(
                    Intent.ACTION_MY_PACKAGE_REPLACED,
                    null,
                    config
                )
            )
            assertTrue(
                RecorderSyncReceiver.shouldTriggerSync(
                    RecorderSyncReceiver.ACTION_PHENOTYPE_UPDATE,
                    PACKAGE_NAME_RECORDER,
                    config
                )
            )
            assertTrue(
                RecorderSyncReceiver.shouldTriggerSync(
                    RecorderSyncReceiver.ACTION_PHENOTYPE_UPDATE,
                    "$PACKAGE_NAME_RECORDER#$PACKAGE_NAME_RECORDER",
                    config
                )
            )
            assertTrue(
                RecorderSyncReceiver.shouldTriggerSync(
                    RecorderSyncReceiver.ACTION_PHENOTYPE_UPDATE,
                    null,
                    config
                )
            )
            assertFalse(
                RecorderSyncReceiver.shouldTriggerSync(
                    RecorderSyncReceiver.ACTION_PHENOTYPE_UPDATE,
                    PACKAGE_NAME_PHONE,
                    config
                )
            )
            assertFalse(
                RecorderSyncReceiver.shouldTriggerSync(
                    "android.intent.action.SCREEN_ON",
                    null,
                    config
                )
            )
            assertFalse(
                RecorderSyncReceiver.shouldTriggerSync(
                    null,
                    null,
                    config
                )
            )
        }
    }

}
