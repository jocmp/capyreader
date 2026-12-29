package com.capyreader.app.testing

import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.capyreader.app.MainActivity

fun launchLink(uri: Uri): ActivityScenario<MainActivity> {
    val context = InstrumentationRegistry.getInstrumentation().targetContext

    return ActivityScenario.launch(Intent(Intent.ACTION_VIEW, uri, context, MainActivity::class.java))
}
