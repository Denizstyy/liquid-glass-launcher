package com.liquidglass.launcher.data.search

import androidx.compose.runtime.Immutable
import com.liquidglass.tini.Calculator

/** Something typed in search that the phone can work out itself; [value] is what a tap copies. */
@Immutable
data class SearchAnswer(val question: String, val value: String)

object SearchAnswers {
    fun answer(query: String): SearchAnswer? = DateAnswers.answer(query) ?: UnitConverter.answer(query) ?: SchoolAnswers.answer(query) ?: sum(query)

    private fun sum(query: String): SearchAnswer? {
        val text = Calculator.answer(query) ?: return null
        return SearchAnswer(text.substringBeforeLast(" = "), text.substringAfterLast(" = "))
    }
}
