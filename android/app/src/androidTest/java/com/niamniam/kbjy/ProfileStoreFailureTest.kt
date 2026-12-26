package com.niamniam.kbjy

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.platform.app.InstrumentationRegistry
import com.niamniam.kbjy.profile.AppLanguage
import com.niamniam.kbjy.profile.AppTheme
import com.niamniam.kbjy.profile.Profile
import com.niamniam.kbjy.profile.ProfileStore
import com.niamniam.kbjy.profile.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ProfileStoreFailureTest {
    @Test
    fun failedCommitIsReportedToCaller() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val isolated = base.getSharedPreferences("profile-failure-test", Context.MODE_PRIVATE)
        val failing = object : SharedPreferences by isolated {
            override fun edit() = object : SharedPreferences.Editor by isolated.edit() {
                override fun commit() = false
                override fun apply() = error("Profile save must check the commit result")
            }
        }
        val context = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = failing
        }
        val profile = Profile(Sex.MALE, 30, 175.0, 75.0, 1.2, AppLanguage.RUSSIAN, AppTheme.LIGHT)
        val failure = assertThrows(IllegalStateException::class.java) {
            ProfileStore(context).save(profile, null)
        }
        assertEquals("Could not save profile", failure.message)
    }
}
