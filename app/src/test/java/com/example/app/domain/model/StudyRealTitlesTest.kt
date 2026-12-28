package com.example.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** Kinds of real YouTube titles that Study Mode once judged wrongly. */
class StudyRealTitlesTest {
    private val study = listOf(
        "Organic Reactions in 45 minutes | Complete Revision" to "MathonGo",
        "Types of Organic Reactions" to "Science with Dr. Johnson",
        "Heat Transfer – Conduction, Convection and Radiation" to "Next Generation Science",
        "Hybridization of Atomic Orbitals - Sigma & Pi Bonds - Sp Sp2 Sp3" to "The Organic Chemistry Tutor",
        "Formation of Urine - Nephron Function, Animation." to "Alila Medical Media",
        "DNA Replication (Updated)" to "Amoeba Sisters",
        "What Was The Big Bang?" to "History of the Universe",
        "Blood Pressure and Mean Arterial Pressure" to "Interactive Biology",
        "Genotype, Phenotype and Punnet Squares Made EASY!" to "Interactive Biology",
        "React JS Explained In 10 Minutes" to "Dennis Ivy",
        "Signals and Systems Explained" to "Eric Explains",
        "Newton's 2nd Law of Motion" to "NASA Johnson",
        "Periodic Trends Explained in 6 Minutes" to "Free Animated Education",
        "Everything You Need to Know About Digital Marketing in 1 Video!" to "WsCube Tech",
        "Learn Multiplication | Times Tables 1 to 12" to "Kids Corner",
        "Khan Academy Kids: Counting to 20" to "Khan Academy Kids",
        "How to improve your handwriting" to "Rania Gebagi",
        "সমাস | বাংলা ২য় পত্র" to "তানভীর স্যার",
        "সাধারণ জ্ঞান ২০২৬ | সাম্প্রতিক প্রশ্ন" to "Job Preparation",
        "প্রাইমারি সহকারী শিক্ষক নিয়োগ প্রস্তুতি" to "Biddabari",
        "ঐকিক নিয়মের অংক করার সহজ নিয়ম" to "MPBian",
        "জাতীয় স্কুল বিতর্ক প্রতিযোগিতা" to "Bangladesh Television",
        "Road to WW2: 1931-39" to "Epic History",
        "The 3-2-1 Speaking Trick That Forces You To Stop Rambling!" to "Vinh Giang",
        "Thesis Writing Full Lecture" to "Compilation Error by Ikram",
        "ER Diagram Explained" to "",
        "Relations & Functions (Board Level) Dev sir" to "DEV SIR (MGD )",
        "কোষ বিভাজন | HSC Biology 1st Paper" to "",
        "Kirchhoff's Law numericals class 12 | Current Electricity" to "Physics Wallah"
    )

    private val notStudy = listOf(
        "Cinematic FPV Show Reel" to "Joshua Turner",
        "My Best Cinematic Shots" to "Joshua Turner",
        "North India's HIGHEST SELLING Dinner" to "Official Sahi hai",
        "A mysterious Connection! | Inspector Series" to "SET India",
        "Catching Giant Pythons in the Everglades" to "Dude Perfect Outdoors",
        "F1 2026 Australia Grand Prix Full Race Circuit" to "Formula Unleashed",
        "Funniest Classroom Moments of JEE Teachers" to "Fun Clips",
        "Boy attitude status" to "Srikanta Status 1M",
        "Astrology for Beginners: Read Your Natal Chart" to "The Gem Goddess",
        "Crypto Trading Tutorial for Beginners" to "Coin Daily",
        "The FASTEST Way to Go Viral on TikTok (TikTok Algorithm Explained)" to "Robert Benjamin",
        "Miss Universe 2026 Final Walk" to "Pageant",
        "Murder Case Study | True Crime Documentary" to "Maruf Hayath",
        "ঈদের নতুন নাটক ২০২৬" to "Eagle Drama",
        "ভাইরাল চ্যালেঞ্জ" to "Rakib",
        // One study word used to be enough for these.
        "GIANT Hydraulic Press vs Crazy Cars 😱 Who Gets CRUSHED?" to "",
        "Hydraulic Press vs Glass, Rubber and Steel" to "",
        "Day -1 Yoga For Beginners" to "",
        "Fishing Tips for Beginners: Improve Your Technique" to "",
        "Nail art tutorials, beautiful and high-end, autumn and winter white" to "",
        "Cake decoration for beginners at home" to "",
        "Ranking Game Theory Moments 😭" to "",
        "Now it's time for Comeback 🎯 Neet aspirants #motivation #neetaspirents #studymotivation" to "",
        "Boys Fall in Love Like This! 😳❤️ | Psychology Facts" to "",
        "The ULTIMATE Redstone Guide for Beginners!!!" to "DtotheG",
        "How I Would Build A Real Estate Business From Scratch" to "Thach Nguyen",
        "bugatti origin #automotivehistory #carhistory #documentary #lamborghini" to "",
        "productive week at uni | 6am mornings | no sleep, lots of coffee | course schedule chaos" to "lana"
    )

    private fun wrong(titles: List<Pair<String, String>>, expected: ContentVerdict) = titles.filter { (title, channel) ->
        StudyContentClassifier.classifyTopicText(titleForDisplay = title, channelHint = channel).verdict != expected
    }

    @Test
    fun lessonsAreAllowed() = assertEquals(emptyList<Any>(), wrong(study, ContentVerdict.STUDY))

    @Test
    fun entertainmentIsPaused() = assertEquals(emptyList<Any>(), wrong(notStudy, ContentVerdict.DISTRACTION))
}
