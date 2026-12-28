package com.example.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyChannelsTest {
    @Test
    fun namesAreComparedByLettersAndDigits() {
        assertEquals("tseries", StudyChannels.key("T-Series"))
        assertEquals("@tseries", StudyChannels.key(" @tseries"))
        assertNull(StudyChannels.key("ab"))
        assertNull(StudyChannels.key("🎬🎬🎬🎬"))
    }

    @Test
    fun knownChannelsMoveTheScore() {
        assertTrue(StudyChannels.adjustment("MrBeast") < -2f)
        assertTrue(StudyChannels.adjustment("@MrBeast") < -2f)
        assertTrue(StudyChannels.adjustment("Khan Academy") > 0f)
        assertEquals(0f, StudyChannels.adjustment("A channel nobody has measured 12345"), 0f)
        assertEquals(0f, StudyChannels.adjustment(""), 0f)
    }

    @Test
    fun entertainmentChannelsNeedMoreThanAStudyWord() {
        val title = "HOW STRONG IS FOIL ? #shorts"
        val verdict = StudyContentClassifier.classifyTopicText(title, title, "MrBeast").verdict
        assertEquals(ContentVerdict.DISTRACTION, verdict)
    }
}
