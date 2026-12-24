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
    // Years and cricket scores must not look like a course ("ENG 2024", "ENG 287").
    private val courseCode = Regex("""\b(?:cs|cse|eee|ece|phy|mat|bio|chem|eco|fin|acc|stat) ?(?!(?:19|20)\d{2}\b)\d{2,4}[a-z]?\b|\b(?:eng|me|ee)\d{3}\b""")
    private val abbreviations = Regex("""^(?:[a-z]{2,4})(?:vs)?[a-z]{2,4}$""")
    private val numberedLesson = Regex(
        """(?:^| )(?:lecture|lec|lesson|ক্লাস|অধ্যায়|লেকচার|অনুশীলনী) \d{1,3}(?: |$)|(?:^| )(?:1st|2nd|first|second) (?:paper|potro|patro)(?: |$)"""
    )
    // "Class 10" also labels skits. "Chapter 2" alone is as likely to be a film sequel.
    private val numberedClass = Regex("""(?:^| )(?:class|unit|module|exercise|problem) \d{1,3}(?: |$)""")
    private val explanation = Regex(
        """^(?:what (?:is|are)|why (?:is|are|do|does|did|can)|how (?:do|does)|understanding|(?:an )?intro(?:duction)? to|fundamentals of|basics of|the science (?:of|behind)|the history of|কীভাবে|কিভাবে) .{3,}|^how .+ works?(?: |$)|.{4,} (?:কেন|কীভাবে হয়|কিভাবে কাজ করে|কীভাবে কাজ করে)$"""
    )
    // Past events and gossip share this form, so it also needs a study term.
    private val narrativeQuestion = Regex("""^why (?:did|can)(?: |$)""")
    private val nonStudyQuestionWords = setOf(
        "i", "my", "me", "your", "he", "she", "his", "her", "him", "girls", "boys", "men", "women",
        "famous", "rich", "cry", "loves",
        "price", "cost", "salary", "networth", "worth", "age", "wife", "husband",
        "girlfriend", "boyfriend", "iphone", "samsung", "oneplus", "xiaomi", "redmi",
        "দাম", "বয়স", "বয়স", "আয়", "আয়", "ইনকাম", "পটাবেন", "গার্লফ্রেন্ড"
    )
    private val equation = Regex(
        """(?:[0-9a-z)]\s*[-+×*/^÷−]\s*[0-9a-z(][^=]{0,24}=\s*[-+0-9a-z(]|[∫∑√∂]\s*[\da-z(]|\b(?:sin|cos|tan|log|lim)\s*\([^)]+\))"""
    )
    private val longWord = Regex("""\p{L}{2,}""")
    private val mathFunction = Regex("""\b(?:sin|cos|tan|log|lim)\b|[∫∑√∂]""")
    // "boy + girl = love" has the shape of an equation, but not its symbols.
    private fun containsEquation(text: String) = equation.findAll(text).any { match ->
        mathFunction.containsMatchIn(match.value) || match.value.any(Char::isDigit) ||
            !longWord.containsMatchIn(match.value)
    }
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
    private val contextDistractions = StudyVocabulary.CONTEXT_DISTRACTION_TOKENS.mapTo(hashSetOf(), ::words)
    private val contextual = StudyVocabulary.CONTEXTUAL_TOKENS.mapTo(hashSetOf(), ::words)
    private val generic = StudyVocabulary.GENERIC_TOKENS
    private val supportCues = StudyVocabulary.SUPPORT_CUES.mapTo(hashSetOf(), ::words)
    private val campus = setOf("school", "college", "university", "varsity", "boi")
    private val teachingWords = StudyVocabulary.TEACHING_CHANNEL_WORDS.mapTo(hashSetOf(), ::words)
    private val allTerms = studyTerms + strongDistractions + contextDistractions + StudyVocabulary.DISTRACTION_SOFT_TOKENS
    private val channels = StudyVocabulary.EDUCATIONAL_CHANNELS.mapTo(hashSetOf()) { words(it).replace(" ", "") }
    private val entertainmentChannels = StudyVocabulary.ENTERTAINMENT_CHANNELS.mapTo(hashSetOf()) { words(it).replace(" ", "") }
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
    private val instructional = PhraseIndex(StudyVocabulary.GENERIC_PHRASES)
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
        val context = all.intersect(contextDistractions)
        val subjects = tokens.filter {
            it in studyTerms && it !in ambiguous && it !in contextual && it !in generic
        }
        val phrase = educational.find(text, tokens)
        val genericPhrase = instructional.find(text, tokens)
        val teachesLanguage = languageLesson.containsMatchIn(text)
        val buildsProject = project.containsMatchIn(text)
        val lesson = numberedLesson.containsMatchIn(text) || courseCode.containsMatchIn(text)
        val classNumber = numberedClass.containsMatchIn(text)
        val hasMath = containsEquation(LocalizedSafeTextFilter.normalizeForSafetyCheck(clean))
        val question = explanation.containsMatchIn(text) && tokens.none { it in nonStudyQuestionWords } &&
            (!narrativeQuestion.containsMatchIn(text) || tokens.any { it in studyTerms })
        val taggedSubject = if (hashtags.any { it in StudyVocabulary.REACH_TAGS }) null else hashtags.firstOrNull {
            it !in weakTags && (it in studyTerms || educational.containsTag(it))
        }
        val contextualSubject = tokens.firstOrNull { it in contextual }
        val hasStudyTerm = tokens.any { it in studyTerms && it !in campus }
        private val contextualIsSupported = tokens.size == 1 || question || classNumber || genericPhrase != null ||
            tokens.any { it in supportCues } || tokens.count { it in studyTerms && it !in campus } >= 2

        /** 2: skits, fandom and lifestyle. 1: words that lessons use as well. */
        val entertainmentWeight = if (context.isNotEmpty()) 2 else if (soft.isNotEmpty()) 1 else 0
        val entertainmentHint get() = context.firstOrNull() ?: soft.firstOrNull()

        fun distraction(): String? {
            entertainmentPhrase?.let { return it }
            // A movie can be the material for a language lesson or a software project.
            // Trailers, gameplay and similar formats still take precedence.
            val mediaAsExample = (teachesLanguage && entertainmentUse.containsMatchIn(text)) ||
                (buildsProject && subjects.isNotEmpty())
            val academicUse = subjects.isNotEmpty() || phrase != null
            return distractions.firstOrNull {
                !(mediaAsExample && it in setOf("movies", "movie", "song", "songs", "drama", "anime", "cartoon")) &&
                    !(academicUse && it in StudyVocabulary.DUAL_MEANING_DISTRACTIONS)
            }
        }

        /** 3: an actual lesson. 2: a clear subject. 1: wording that only suggests teaching. */
        val signal: Signal? = when {
            hasMath -> Signal("mathematical expression", 3)
            lesson -> Signal("numbered lesson", 3)
            teachesLanguage -> Signal("language instruction", 3)
            phrase != null -> Signal(phrase, 3)
            subjects.size >= 2 -> Signal(subjects.first(), 3)
            buildsProject -> Signal("practical project", 2)
            subjects.isNotEmpty() -> Signal(subjects.first(), 2)
            classNumber -> Signal("numbered lesson", 2)
            contextualSubject != null && contextualIsSupported -> Signal(contextualSubject, 2)
            question -> Signal("concept explanation", 1)
            genericPhrase != null -> Signal(genericPhrase, 1)
            tokens.any { it in generic } -> Signal(tokens.first { it in generic }, 1)
            taggedSubject != null -> Signal(taggedSubject, 1)
            all.any(::isComparison) -> Signal("subject comparison", 1)
            tokens.size == 1 && tokens.first() in shortCodes -> Signal(text, 1)
            tokens.count { it in studyTerms || it in shortCodes } >= 2 &&
                tokens.any { it in shortCodes || it in learningCues } ->
                Signal("related study terms", 1)
            else -> null
        }
    }

    private data class Signal(val evidence: String, val weight: Int)

    fun recognize(title: String, caption: String, channel: String): Match {
        val primary = Evidence(title)
        primary.distraction()?.let { return Match.Distraction(it) }
        val signal = primary.signal
        val extra = caption.takeIf { it.isNotBlank() && it != title }?.let(::Evidence)
        // A lesson's long description may mention a film or song. Only an unclear title defers to it.
        if (signal == null || signal.weight < 2) extra?.distraction()?.let { return Match.Distraction(it) }

        val channelEvidence = Evidence(channel.take(100))
        val channelKey = channelEvidence.text.replace(" ", "")
        val knownEducator = channelKey in channels
        val channelWeight = when {
            knownEducator -> 0
            channelKey in entertainmentChannels || channelEvidence.distractions.isNotEmpty() -> 2
            else -> channelEvidence.entertainmentWeight
        }
        val opposing = maxOf(primary.entertainmentWeight, channelWeight)
        val hint = primary.entertainmentHint ?: "entertainment channel"
        if (signal != null && signal.weight > opposing) return Match.Study(signal.evidence)
        if (knownEducator && opposing < 2) return Match.Study("educational channel")
        if (opposing > 0) return Match.Distraction(hint)

        extra?.signal?.let { if (it.weight > extra.entertainmentWeight) return Match.Study(it.evidence) }
        val channelSubject = channelEvidence.subjects.isNotEmpty() || channelEvidence.contextualSubject != null
        val teachingChannel = channelEvidence.tokens.any { it in teachingWords }
        if (channelSubject && teachingChannel) return Match.Study("teaching channel")
        primary.contextualSubject?.let {
            if (teachingChannel || channelSubject || extra?.hasStudyTerm == true) return Match.Study(it)
        }
        return Match.Unknown
    }
}
