package com.example.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyLanguageModelTest {
    private val model = StudyLanguageModel.load(javaClass.getResourceAsStream("/study_language_model.bin")!!)

    @Test
    fun understandsWordsAroundTheSubject() {
        val pairs = listOf(
            "Physics class 12 electrostatics lecture 1" to "Physics teacher funny moments in class",
            "HSC রসায়ন ১ম পত্র গুণগত রসায়ন ক্লাস" to "HSC পরীক্ষার্থীদের মজার ভিডিও",
            "How the heart pumps blood, explained" to "My heart is broken, sad song",
            "World War 2 history lesson for class 9" to "World War 2 full movie explained in Hindi"
        )
        for ((lesson, other) in pairs) {
            assertTrue("$lesson / $other", model.score(lesson, "") > model.score(other, "") + 2f)
        }
    }

    @Test
    fun handlesAnyText() {
        val texts = listOf("", " ", "😂😂😂", "\u0000\u200d", "a".repeat(5_000), "#shorts ".repeat(400), "ক্\uD83D", "漢字かな交じり文")
        for (text in texts) assertTrue(text.take(10), model.score(text, text).isFinite())
    }

    @Test
    fun readsStyledAndPlainLettersAlike() {
        assertEquals(
            StudyTitleTokenizer.normalize("newton's law"),
            StudyTitleTokenizer.normalize("𝐍𝐞𝐰𝐭𝐨𝐧'𝐬 𝐋𝐚𝐰")
        )
    }
}
