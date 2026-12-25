package com.liquidglass.tini

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class JokesTest {
    private fun ask(jokes: Jokes, text: String) = jokes.answer(Words.fold(text))

    @Test fun jokesAreToldOnceBeforeAnyRepeats() {
        val jokes = Jokes()
        val first = List(Jokes.ALL.size) { ask(jokes, "Bana kısa bir fıkra anlat")!! }
        assertEquals(Jokes.ALL.toSet(), first.toSet())
        assertNotNull(ask(jokes, "bir tane daha"))
    }

    @Test fun anotherOneOnlyFollowsAJoke() {
        val jokes = Jokes()
        for (s in listOf("bir tane daha", "başka", "merhaba")) assertNull(s, ask(jokes, s))
        for (s in listOf("Espri yap", "bir tane daha", "başka bir tane anlat", "bir daha", "Güldür beni!")) assertNotNull(s, ask(jokes, s))
        assertNull(ask(jokes, "teşekkürler"))
        assertNull(ask(jokes, "bir tane daha"))
    }

    @Test fun theModelKeepsTheRest() {
        for (s in listOf("Kedilerle ilgili bir fıkra anlat", "Fıkra nedir?", "Şaka mı yapıyorsun", "Komik bir film öner")) assertNull(s, ask(Jokes(), s))
    }
}
