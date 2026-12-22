package com.example.app.domain.model

import java.text.Normalizer

/** Independent evidence from the active title, its description and the actual channel. */
internal object StudyTopicRecognizer {
    sealed interface Match {
        data class Study(val evidence: String) : Match
        data class Distraction(val hint: String) : Match
        data object Unknown : Match
    }

    private val url = Regex("""(?:https?://|www\.)\S+""", RegexOption.IGNORE_CASE)
    private val tags = Regex("""(?<![\p{L}\p{N}])#(\p{L}[\p{L}\p{M}\p{N}_]*)""")
    private val separators = Regex("""[^\p{L}\p{M}\p{N}]+""")
    private val courseNumber = Regex("""\b(hsc|ssc|bcs|jee|neet|cse|eee|ict|class|lecture|lec|lesson|ch|chapter|unit|module|week|exercise|problem|q|ক্লাস|অধ্যায়|লেকচার)(?=\d)""")
    private val courseCode = Regex("""\b(?:cs|cse|eee|ece|eng|phy|mat|bio|chem|eco|fin|acc|stat|me|ee) ?\d{2,4}[a-z]?\b""")
    private val abbreviations = Regex("""^(?:[a-z]{2,4})(?:vs)?[a-z]{2,4}$""")
    private val numberedLesson = Regex(
        """(?:^| )(?:lecture|lec|class|chapter|ch|unit|module|lesson|exercise|problem|ক্লাস|অধ্যায়|লেকচার|অনুশীলনী) \d{1,3}(?: |$)|(?:^| )(?:1st|2nd|first|second) (?:paper|potro|patro)(?: |$)"""
    )
    private val explanation = Regex(
        """^(?:what (?:is|are)|why (?:is|are|do|does|did|can)|how (?:do|does)|understanding|(?:an )?intro(?:duction)? to|fundamentals of|basics of|the science (?:of|behind)|the history of|কীভাবে|কিভাবে) .{3,}|^how .+ works?(?: |$)|.{4,} (?:কেন|কীভাবে হয়|কিভাবে কাজ করে|কীভাবে কাজ করে)$"""
    )
    private val nonStudyQuestionWords = setOf(
        "price", "cost", "salary", "networth", "worth", "age", "wife", "husband",
        "girlfriend", "boyfriend", "iphone", "samsung", "oneplus", "xiaomi", "redmi",
        "দাম", "বয়স", "বয়স", "আয়", "আয়", "ইনকাম", "পটাবেন", "গার্লফ্রেন্ড"
    )
    private val equation = Regex(
        """(?:[0-9a-z)]\s*[-+×*/^÷−]\s*[0-9a-z(][^=]{0,24}=\s*[-+0-9a-z(]|[∫∑√∂]\s*[\da-z(]|(?:sin|cos|tan|log|lim)\s*\([^)]+\))"""
    )
    private val languageLesson = Regex("""\b(?:learn|improve|practice|practise|spoken|speak|write) (?:your )?(?:english|bangla|bengali|hindi|arabic|spanish|german|french|japanese|korean)\b""")
    private val project = Regex("""\b(?:create|make|build|code|develop|implement|design|coding|building)\b.+\b(?:app|clone|website|api|system|model|database|bot|engine|program|python|javascript|react|unity)\b""")
    private val entertainmentUse = Regex("""\b(?:through|using|with|from|via) (?:[a-z]+ )?(?:movies?|songs?|films?|drama|cartoons?|anime)\b""")
    private val ambiguous = setOf(
        "class", "school", "college", "university", "varsity", "study", "studying", "education",
        "educational", "learn", "learning", "intro", "introduction", "overview", "notes", "summary",
        "explained", "explanation", "tips", "unit", "lesson", "module", "chapter", "solution", "solutions",
        "solve", "solved", "development", "developer", "basics", "roadmap", "proof", "writing", "reading",
        "listening", "speaking", "security", "cloud", "tree", "cell", "swift", "react", "rust", "stack",
        "dart", "heap", "queue", "lab", "sat", "ruby", "marketing", "combination", "resistance", "credit",
        "transformers", "bonding", "fluid", "structural", "mechanical", "electrical", "evolution", "ratio",
        "আলো", "ধারা", "প্রশ্ন", "পাঠ", "শিক্ষা", "নোট", "ক্লাস", "শিখি", "শেখার", "boi"
    )
    private val weakTags = ambiguous + setOf("tutorial", "tutorials", "lecture", "course", "academic", "exam")
    private val shortCodes = StudyVocabulary.SHORT_CODES
    private val learningCues = setOf("study", "learning", "development", "basics", "fundamentals")
    private val inflections = listOf("গুলোর", "গুলো", "গুলি", "দের", "টির", "ের", "তে", "কে", "টা", "টি", "র", "ে", "er", "es", "s")
    private val studyTerms = StudyVocabulary.STUDY_TOKENS.mapTo(hashSetOf(), ::words)
    private val strongDistractions = StudyVocabulary.DISTRACTION_STRONG_TOKENS.mapTo(hashSetOf(), ::words)
    private val allTerms = studyTerms + strongDistractions + StudyVocabulary.DISTRACTION_SOFT_TOKENS
    private val channels = StudyVocabulary.EDUCATIONAL_CHANNELS.mapTo(hashSetOf()) { words(it).replace(" ", "") }
    private val acronyms = shortCodes + studyTerms.filter { it.length in 2..4 && it !in ambiguous }

    // Compact comparison titles and tags such as #BFSvsDFS or #TCPUDP.
    private fun isComparison(token: String): Boolean {
        if (!abbreviations.matches(token)) return false
        return (2..minOf(4, token.length - 2)).any { split ->
            token.take(split) in acronyms && token.drop(split).removePrefix("vs") in acronyms
        }
    }

    // Index spaced and joined spellings once, keeping phrase boundaries intact.
    private class PhraseIndex(entries: List<String>) {
        private val phrases = entries.map { words(it) }.toSet()
        private val paddedPhrases = phrases.sortedByDescending { it.length }.map { " $it " }
        private val joined = phrases.filter { ' ' in it && it.length >= 7 }.associateBy { it.replace(" ", "") }
        fun containsTag(tag: String) = tag in phrases || tag in joined
        fun find(text: String, tokens: Set<String>): String? {
            val padded = " $text "
            return paddedPhrases.firstOrNull { it in padded }?.trim() ?: tokens.firstNotNullOfOrNull { joined[it] }
        }
    }
    private val educational = PhraseIndex(StudyVocabulary.STUDY_STRONG_PHRASES)
    private val entertainment = PhraseIndex(StudyVocabulary.DISTRACTION_STRONG_PHRASES)

    private fun banglaDigitsToAscii(raw: String): String {
        var changed = false
        for (ch in raw) {
            if (ch in '০'..'৯') {
                changed = true
                break
            }
        }
        if (!changed) return raw
        val out = StringBuilder(raw.length)
        for (ch in raw) {
            if (ch in '০'..'৯') out.append(('0'.code + (ch.code - '০'.code)).toChar()) else out.append(ch)
        }
        return out.toString()
    }

    private fun words(raw: String): String {
        val asciiDigits = banglaDigitsToAscii(Normalizer.normalize(raw, Normalizer.Form.NFKC))
        val normalized = LocalizedSafeTextFilter.normalizeForSafetyCheck(asciiDigits)
        return separators.replace(normalized.replace("c++", "cpp").replace("c#", "csharp"), " ")
            .replace(courseNumber, "$1 ").trim()
    }

    // At most one missing, extra, swapped or mistyped letter in a long, distinctive
    // term. Deletion keys avoid comparing every word to the vocabulary on every scan.
    private fun deletions(word: String) = word.indices.map { word.removeRange(it, it + 1) }
    private val fuzzyIndex by lazy {
        val index = mutableMapOf<String, MutableSet<String>>()
        // Never block a video based on an approximate match ("concept" vs "concert").
        for (word in studyTerms - ambiguous) {
            if (word.length !in 8..24 || !word.all { it in 'a'..'z' }) continue
            for (key in deletions(word) + word) index.getOrPut(key) { mutableSetOf() }.add(word)
        }
        index
    }

    private fun root(word: String): String {
        if (word in allTerms) return word
        for (ending in inflections) {
            if (word.length < ending.length + 3 || !word.endsWith(ending)) continue
            val base = word.dropLast(ending.length)
            if (base in allTerms) return base
        }
        if (word.length !in 7..24 || !word.all { it in 'a'..'z' }) return word
        val candidates = (deletions(word) + word).flatMap { fuzzyIndex[it].orEmpty() }.distinct()
        return candidates.singleOrNull { other ->
            if (other.length != word.length) true
            else {
                val i = word.indices.first { word[it] != other[it] }
                word.regionMatches(i + 1, other, i + 1, word.length - i - 1) ||
                    (i + 1 < word.length && word[i] == other[i + 1] && word[i + 1] == other[i] &&
                        word.regionMatches(i + 2, other, i + 2, word.length - i - 2))
            }
        } ?: word
    }

    private class Evidence(raw: String) {
        val clean = url.replace(raw.take(500), " ")
        val text = words(tags.replace(clean, " "))
        val tokens = text.split(' ').filter { it.isNotEmpty() }.mapTo(linkedSetOf(), ::root)
        val hashtags = tags.findAll(clean).map { words(it.groupValues[1]) }.toSet()
        val all = tokens + hashtags
        val entertainmentPhrase = entertainment.find(text, all)
        val distractions = all.intersect(strongDistractions)
        val soft = tokens.intersect(StudyVocabulary.DISTRACTION_SOFT_TOKENS) - setOf("shorts", "reels")
        val subject = tokens.firstOrNull { it in studyTerms && it !in ambiguous }
        val phrase = educational.find(text, tokens)
        val teachesLanguage = languageLesson.containsMatchIn(text)
        val buildsProject = project.containsMatchIn(text)
        val lesson = numberedLesson.containsMatchIn(text) || courseCode.containsMatchIn(text)
        val hasMath = equation.containsMatchIn(LocalizedSafeTextFilter.normalizeForSafetyCheck(clean))
        val question = explanation.containsMatchIn(text) && tokens.none { it in nonStudyQuestionWords }
        val taggedSubject = hashtags.firstOrNull { it !in weakTags && (it in studyTerms || educational.containsTag(it)) }

        fun distraction(): String? {
            entertainmentPhrase?.let { return it }
            // A movie can be the material for a language lesson or a software project.
            // Trailers, gameplay and similar formats still take precedence.
            val mediaAsExample = (teachesLanguage && entertainmentUse.containsMatchIn(text)) ||
                (buildsProject && subject != null)
            return distractions.firstOrNull {
                !mediaAsExample || it !in setOf("movies", "movie", "song", "songs", "drama", "anime", "cartoon")
            }
        }

        fun educationalSignal(): String? = when {
            hasMath -> "mathematical expression"
            lesson -> "numbered lesson"
            teachesLanguage -> "language instruction"
            buildsProject -> "practical project"
            phrase != null -> phrase
            subject != null -> subject
            soft.isNotEmpty() -> null
            question -> "concept explanation"
            taggedSubject != null -> taggedSubject
            all.any(::isComparison) -> "subject comparison"
            tokens.size == 1 && tokens.first() in shortCodes -> text
            tokens.count { it in studyTerms || it in shortCodes } >= 2 &&
                tokens.any { it in shortCodes || it in learningCues } ->
                "related study terms"
            else -> null
        }
    }

    fun recognize(title: String, caption: String, channel: String): Match {
        val primary = Evidence(title)
        primary.distraction()?.let { return Match.Distraction(it) }
        val extra = caption.takeIf { it.isNotBlank() && it != title }?.let(::Evidence)
        extra?.distraction()?.let { return Match.Distraction(it) }
        val primarySignal = primary.educationalSignal()
        val secondarySignal = extra?.educationalSignal()
        val softHint = primary.soft.firstOrNull()
        if (softHint != null && primarySignal == null) return Match.Distraction(softHint)
        if (primarySignal != null) return Match.Study(primarySignal)
        if (secondarySignal != null) return Match.Study(secondarySignal)

        val channelKey = words(channel.take(100)).replace(" ", "")
        if (channelKey in channels) return Match.Study("educational channel")
        return Match.Unknown
    }
}
