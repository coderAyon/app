package com.example.app.domain.model

import com.example.app.service.accessibility.ScreenUiContext
import org.junit.Assert.assertEquals
import org.junit.Test

/** The same title should have the same outcome on a watch page and in Shorts. */
class StudyRecognitionTest {
    @Test fun secondarySignalsAreScopedToTheActivePlayer() {
        val player = ScreenUiContext(listOf("watch_player"), listOf("Physics", "BFS DFS", "Khan Academy"), emptyList())
        fun verdict(title: String, caption: String = "", channel: String = "") =
            StudyContentClassifier.classifyYouTubeScreen(
                player, watchTitleHints = listOf(title), captionHint = caption, channelHint = channel
            ).verdict
        assertEquals(ContentVerdict.DISTRACTION, verdict("A new beginning"))
        assertEquals(ContentVerdict.STUDY, verdict("A new beginning", "How a wind turbine works"))
        assertEquals(ContentVerdict.STUDY, verdict("A new beginning", channel = "@KhanAcademy"))
        assertEquals(ContentVerdict.DISTRACTION, verdict("A new beginning", channel = "Khan Academy Fan Clips"))
        assertEquals(ContentVerdict.DISTRACTION, verdict("Gameplay tutorial", "Physics class", "Khan Academy"))
        assertEquals(ContentVerdict.DISTRACTION, verdict("New episode", "#study #tutorial #learning"))
        assertEquals(ContentVerdict.HARMFUL, verdict("Chemistry", "1xbet betting tips", "Khan Academy"))
    }

    private fun checkTitles(study: Boolean, vararg titles: String) {
        val mistakes = mutableListOf<String>()
        for (id in listOf("watch_player", "reel_watch_player")) {
            for (title in titles) {
                val ctx = ScreenUiContext(listOf(id), listOf("Up next", "Gaming", "Math", "Like"), emptyList())
                val result = StudyContentClassifier.classifyYouTubeScreen(ctx, watchTitleHints = listOf(title))
                val expected = when {
                    study -> ContentVerdict.STUDY
                    id == "watch_player" -> ContentVerdict.DISTRACTION
                    else -> ContentVerdict.SHORTS
                }
                if (expected != result.verdict && (study || result.verdict != ContentVerdict.HARMFUL)) {
                    mistakes += "$id / $title -> ${result.verdict}"
                }
            }
        }
        assertEquals(mistakes.joinToString("\n"), 0, mistakes.size)
    }

    @Test fun unseenVariations() = checkTitles(true,
        "CS50 | Memory", "ECE-214 | Frequency response", "Lecture #18: Viscous Flow",
        "৭x + ৩ = ১৭", "Hypothenuse", "#BFSvsDFS", "#TCPUDP", "কোষগুলোর গঠন",
        "How a wind turbine works", "কীভাবে মেঘ তৈরি হয়?", "The science behind bread rising"
    )

    @Test fun conceptsWithoutTutorialInTitle() = checkTitles(true,
        "Photosynthesis in plants", "Mitochondria and ATP", "Osmosis vs diffusion",
        "Supply and demand", "Inflation and monetary policy", "Double entry bookkeeping",
        "Debits and credits", "Elasticity of demand", "Ohm’s law", "Hydrocarbons and isomers",
        "The French Revolution", "Parts of speech", "Subject-verb agreement", "Newton's second law",
        "CPU Scheduling | Round Robin", "Deadlock prevention", "Breadth first search",
        "Big-O notation", "Normalization in RDBMS", "Polymorphism in C++", "Photosynthesis #shorts",
        "MachineLearning", "DataStructures", "Ｐｙｔｈｏｎ", "Trignometry", "Algoritms in 5 min"
    )

    @Test fun localLanguageAndCurriculum() = checkTitles(true,
        "পদার্থবিজ্ঞানের মজার তথ্য", "রসায়নের মৌলিক ধারণা", "গণিতের শর্টকাট",
        "আলোকসংশ্লেষণ প্রক্রিয়া", "সালোকসংশ্লেষণ কীভাবে হয়", "বৃত্তের ক্ষেত্রফল",
        "ত্রিভুজের প্রকারভেদ", "কারক ও বিভক্তি", "বাংলা সাহিত্যের যুগবিভাগ",
        "বীজগণিতের সহজ নিয়ম", "বল ও গতি | নবম শ্রেণি", "হিসাববিজ্ঞানের জাবেদা",
        "HSC২৬ বাংলা প্রথম পত্র", "SSC2027 Ch-03", "CSE 321 | Process synchronization",
        "লেকচার ১", "অধ্যায় ৩", "ক্লাস ৮", "Final Year Project Defense", "Clean Architecture in Android",
        "What is REST API?",
        "Podarthobiggan 1st potro", "Roshayon er mol", "Goniter shortcut", "পড়াশোনার রুটিন",
        "দুটি সংখ্যার গসাগু ও লসাগু", "ইংরেজিতে কথা বলা শিখুন"
    )

    @Test fun teachingPatternsAndCrossovers() = checkTitles(true,
        "Why does ice float on water?", "How a transformer works", "What is refraction?",
        "Why do eclipses happen?", "আকাশ নীল কেন?", "কীভাবে বৃষ্টি হয়?",
        "Find x if 2x + 5 = 19", "x² + 4x + 4 = 0", "∫ sin(x) dx",
        "Lesson 07: Color grading", "Understanding fractions", "Intro to typography",
        "Game theory and equilibrium", "Chemistry reaction rates", "Learn English through movies",
        "Build a movie recommendation system with Python", "Game development with Unity",
        "Study with me | 50/10 Pomodoro", "Coding Challenge Day 4", "Music theory for beginners",
        "C++", "BFS vs DFS", "#LinearAlgebra", "সি প্রোগ্রামিং দিয়ে গেম বানাই"
    )

    @Test fun distractionsWithAcademicLookingWords() = checkTitles(false,
        "School annual picnic", "College life", "The naked truth about snacks", "Funny snake",
        "Family trip #study #education", "School friends funny moments", "University daily vlog #study",
        "Exam hall prank", "Cricket highlights #physics #study", "Free Fire headshot tutorial",
        "Minecraft tutorial for beginners", "PUBG tips and tricks #shorts", "New movie explained",
        "Learn this viral dance step by step", "Funny cats #study #learn #tutorial",
        "New Bangla Natok | Class 10", "Taylor Swift live", "My morning routine #shorts",
        "How to win in Free Fire", "Best gaming setup for students", "React to viral clips",
        "School love story", "My travel diary https://example.org", "Class party",
        "বিশ্ববিদ্যালয়ের ভ্লগ", "পরীক্ষার পর আড্ডা", "স্কুলের নাটক", "একটি অচেনা ভিডিও"
    )

    @Test fun subjectWordsInsideEntertainmentTitles() = checkTitles(false,
        "KGF Chapter 2", "John Wick: Chapter 4", "IND vs ENG 2024", "BAN vs ENG 287 all out",
        "History of BTS", "The Matrix fight scene", "Best science fiction ever", "Messi history goals",
        "Their chemistry is unreal", "Python vs King Cobra snake", "POV: math class crush",
        "Exam vibes", "BUET campus tour", "boy + girl = love", "Why did Shah Rukh Khan cry",
        "Football skills tutorial", "This is so satisfying #physics #viral", "Formula 1 crash",
        "Why do girls act like this", "Physics teacher savage reply", "পরীক্ষা শেষ", "বিজ্ঞান বনাম প্রেম"
    )

    @Test fun lessonsThatShareWordsWithEntertainment() = checkTitles(true,
        "C++ compilation process", "LeetCode 200 walkthrough", "GAN explained | Deep Learning",
        "History of Bangladesh explained", "Matrix multiplication rules", "Exam preparation tips",
        "Chapter 4 Thermodynamics", "Physics of football", "Python in 100 seconds", "Photoshop tutorial",
        "World War 2 history documentary", "Chemistry class 9", "x + y = z", "বিজ্ঞান প্রশ্ন সমাধান",
        "A trick for exams #math"
    )

    @Test fun subjectsWithNoEverydayMeaning() = checkTitles(true,
        "Seerah Series | The Life of Prophet Muhammad | Episode 1",
        "Seerah: What did Khadija say Allah would never do to him? | Ep.11",
        "সীরাত সিরিজ পর্ব ১ | নবীজির জীবনী", "বাংলা বর্ণমালা শিখি", "हिंदी वर्णमाला",
        "onko shekhar sohoj upay", "english shikhun sohoj upaye", "How to Start Freelancing for Beginners 2023", "ফ্রিল্যান্সিং শেখার সম্পূর্ণ গাইডলাইন",
        "বৃষ্টি কেন হয়?", "বৃষ্টি কেন হয়", "বজ্রপাত কেন হয়?", "ভূমিকম্প কিভাবে হয়?",
        "The Big Bang Theory explained: how the universe began"
    )

    @Test fun showsThatBorrowLessonWords() = checkTitles(false,
        "Walter Gives Jesse a Chemistry Lesson | Breaking Bad", "Young Sheldon solves the equation",
        "Clocking In With 'The Big Bang Theory'", "How Does This Magic Trick Work (3D Animation In Hindi) #shorts",
        "Java island travel", "Physics defying stunts", "ব্রেকআপ কেন হয়?", "প্রেম কেন হয়", "মেয়েরা এমন কেন?"
    )

    @Test fun channelAndDescriptionResolveUnclearTitles() {
        fun verdict(title: String, caption: String = "", channel: String = "") =
            StudyContentClassifier.classifyTopicText(title, caption, channel).verdict
        assertEquals(ContentVerdict.STUDY, verdict("Board 2026 trick", channel = "Rakib Math Academy"))
        assertEquals(ContentVerdict.STUDY, verdict("History", channel = "Any"))
        assertEquals(ContentVerdict.STUDY, verdict("The science of us", channel = "CrashCourse"))
        assertEquals(ContentVerdict.STUDY, verdict("Newton's second law", caption = "Clip from a movie"))
        assertEquals(ContentVerdict.DISTRACTION, verdict("Board 2026 trick", channel = "Rakib Dance Academy"))
        assertEquals(ContentVerdict.DISTRACTION, verdict("Calculus", channel = "Rakib Gaming"))
        assertEquals(ContentVerdict.DISTRACTION, verdict("Chemistry", channel = "T-Series"))
        val statsCaption = "85 thousand views. 2.6 thousand likes. 4 months ago. See #mechanicalengineering"
        assertEquals(
            ContentVerdict.STUDY,
            verdict(
                "PID Controllers Explained: What Kp, Ki, and Kd Each Do",
                caption = statsCaption,
                channel = "Snubber | Engineering Interview Prep"
            )
        )
        assertEquals(
            ContentVerdict.DISTRACTION,
            verdict("I Tried Surviving 24 Hours", caption = statsCaption)
        )
        assertEquals(
            ContentVerdict.DISTRACTION,
            verdict("Physics teacher recruitment", caption = "10K views #physics")
        )
        // Multi-word entertainment channel names (e.g. Clash Royale, Free Fire) must block vague titles.
        assertEquals(ContentVerdict.DISTRACTION, verdict("FEEL THE RAGE!", channel = "Clash Royale"))
        assertEquals(ContentVerdict.DISTRACTION, verdict("Epic moment", channel = "Free Fire Official"))
        assertEquals(
            ContentVerdict.STUDY,
            verdict("THEVENIN THEOREM SOLVED PROBLEM 1 IN ELECTRICAL ENGINEERING", channel = "TIKLE'S ACADEMY")
        )
    }
}
