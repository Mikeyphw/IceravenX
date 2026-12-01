package io.github.mikeyphw.iceravenx.foundation

import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class FoundationTest(private val caseName: String) {
    companion object {
        @JvmStatic @Parameterized.Parameters(name="{0}")
        fun parameters(): List<Array<Any>> = FoundationCases.cases.keys.map { arrayOf<Any>(it) }
    }
    @Test fun verify() { FoundationCases.cases.getValue(caseName).invoke() }
}
