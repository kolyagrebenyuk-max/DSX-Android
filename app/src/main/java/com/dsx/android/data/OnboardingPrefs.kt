package com.dsx.android.data

import android.content.Context

object OnboardingPrefs {
    private const val PREFS_NAME = "dsx_onboarding_prefs"
    private const val KEY_ONBOARDING_V2_DONE = "onboarding_v21_done"

    fun isCompleted(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ONBOARDING_V2_DONE, false)
    }

    fun setCompleted(context: Context, completed: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ONBOARDING_V2_DONE, completed)
            .apply()
    }
}
