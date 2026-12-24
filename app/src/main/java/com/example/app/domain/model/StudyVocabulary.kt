package com.example.app.domain.model

internal object StudyVocabulary {
    val SHORT_CODES = setOf("c++", "c#", "ai", "ml", "db", "os", "cs", "dl", "ui", "ux", "cse", "eee")
    // Channel names are matched against the channel field only.
    val EDUCATIONAL_CHANNELS = listOf(
        "10 minute school", "udvash", "shikho", "onnorokom pathshala", "apar's classroom",
        "apars classroom", "bondi pathshala", "hulkenstein", "fahad's tutorial",
        "anisul islam", "learn with sumit", "jhankar mahbub", "stack learner",
        "tamim shahriar", "munzereen shahid", "ayman sadiq", "chorcha",
        "khan academy", "mit opencourseware", "mit ocw", "stanford", "harvard",
        "cs50", "freecodecamp", "neso academy", "abdul bari", "gate smashers",
        "jenny's lectures", "jennys lectures", "apna college", "codewithharry",
        "love babbar", "kunal kushwaha", "take u forward", "striver", "neetcode",
        "bytebytego", "hussein nasser", "traversy media", "fireship",
        "programming with mosh", "bro code", "corey schafer", "tech with tim",
        "networkchuck", "chai aur code", "hitesh choudhary", "3blue1brown",
        "organic chemistry tutor", "professor leonard", "statquest", "numberphile",
        "computerphile", "veritasium", "kurzgesagt", "ted-ed", "crashcourse",
        "two minute papers", "nptel", "coursera", "edx", "simplilearn", "edureka",
        "academind", "the net ninja", "web dev simplified", "clever programmer",
        "george hotz", "ben eater", "sebastian lague", "dr. najeeb", "osmosis",
        "ninja nerd", "bozeman science", "professor dave", "brian mclogan",
        "blackpenredpen", "patricjmt", "eddie woo", "mohammed ali", "islamic guidance",
        "yaqeen institute", "onepath network", "nak", "nouman ali khan",
        "mufti menk", "zakir naik", "mizanur rahman azhari", "ahmadullah",
        "geeksforgeeks", "w3schools", "tutorialspoint", "programiz", "javatpoint", "sumit saha",
        "shaykh ahmadullah", "as-sunnah", "adda247", "physics wallah", "unacademy"
    )

    val STUDY_STRONG_PHRASES = listOf(
        "full course", "crash course", "complete course",
        "how to solve", "how to code",
        "how to implement", "how to prove",
        "how to calculate", "how to study",
        "how to debug",
        "lecture", "data structure", "data structures", "linked list",
        "binary tree", "binary search", "spanning tree", "graph traversal",
        "breadth first search", "depth first search",
        "dynamic programming", "big o notation", "time complexity", "space complexity",
        "computer network", "operating system", "system design", "software engineering",
        "design pattern", "machine learning", "deep learning", "neural network",
        "artificial intelligence", "natural language", "computer vision", "data science",
        "android studio", "jetpack compose", "web development", "app development",
        "mobile development", "full stack", "backend", "frontend", "rest api",
        "graphql", "spring boot", "next js", "node js", "git and github",
        "sql joins", "dbms normalization", "acid properties", "tcp handshake",
        "osi model", "ip subnetting", "circuit analysis", "logic gates",
        "newton's laws", "newtons laws", "integration by parts", "linear algebra",
        "discrete math", "differential equation", "fourier transform", "laplace transform",
        "organic chemistry", "chemical bonding", "periodic table", "cell division",
        "study with me", "past paper", "board question", "model test",
        "exam preparation", "job preparation", "medical admission", "engineering admission",
        "bank exams", "previous year question", "previous year questions",
        "virtual memory", "cpu scheduling", "hash table", "segment tree",
        "greedy algorithm", "divide and conquer", "gradient descent",
        "reinforcement learning", "load balancing", "raspberry pi",
        "varsity admission", "english grammar", "spoken english", "bangla tutorial",
        "bangla class", "solved problem", "math solution", "higher math",
        "physics class", "physics 1st", "physics 2nd", "chemistry class",
        "chemistry 1st", "chemistry 2nd", "biology class", "ict chapter",
        "final exam", "midterm review", "thesis defense", "research paper",
        "interview question", "interview questions", "coding interview",
        "coding challenge", "leetcode problem", "islamic lecture", "mcq solve",
        "cq solve", "study tips", "exam tips", "note making", "viva preparation",
        "game theory", "game development", "music theory", "recommendation system", "computer graphics", "web design",
        "distributed systems", "process synchronization", "round robin", "finite state", "decision tree",
        "logic circuit", "cache memory", "compiler design", "computer organization", "memory management",
        "first law", "second law", "third law", "newton s law", "ohm s law", "laws of motion", "electric field",
        "work and energy", "wave motion", "standard deviation", "number theory", "prime numbers",
        "supply and demand", "monetary policy", "balance sheet", "cash flow", "journal entry",
        "parts of speech", "reported speech", "subject verb", "active voice", "passive voice",
        "world war", "french revolution", "industrial revolution", "climate change", "solar system",
        "প্রথম পত্র", "দ্বিতীয় পত্র", "বোর্ড পরীক্ষা", "মুক্তিযুদ্ধের ইতিহাস",
        "final year project", "project defense", "clean architecture",
        "system architecture", "competitive programming", "problem solving",
        "digital logic", "theory of computation", "signal processing",
        "control system", "control systems", "data communication", "software testing",
        "c programming", "c language", "java programming", "web programming",
        "android development", "ios development", "express js", "prompt engineering",
        "bangla 1st paper", "bangla 2nd paper", "english 1st paper", "english 2nd paper",
        "নামাজ শিক্ষা", "বাংলা টিউটোরিয়াল", "বাংলা টিউটোরিয়াল", "ক্লাস লেকচার",
        "বিসিএস প্রস্তুতি", "ভর্তি প্রস্তুতি", "মেডিকেল ভর্তি", "ইঞ্জিনিয়ারিং ভর্তি",
        "এইচএসসি পদার্থ", "এসএসসি গণিত", "উচ্চতর গণিত", "তথ্য ও যোগাযোগ",
        "অধ্যায় সমাধান", "অধ্যায় সমাধান", "সৃজনশীল প্রশ্ন", "বহুনির্বাচনি প্রশ্ন",
        "বোর্ড প্রশ্ন", "প্রশ্ন সমাধান", "মডেল টেস্ট", "চাকরির প্রস্তুতি",
        "ব্যাংক জব", "কুরআন তিলাওয়াত", "কুরআন তাফসির", "হাদিস আলোচনা",
        "reaction rate", "reaction rates", "chemical reaction", "game engine", "generative adversarial",
        "periodic motion", "nervous system", "digestive system", "human body", "plate tectonics",
        "নবীদের জীবনী", "ইসলামিক লেকচার", "ইসলামিক আলোচনা"
    )

    val STUDY_TOKENS = setOf(
        "lecture", "lectures", "lec", "tutorial", "tutorials", "course", "courses",
        "bootcamp", "workshop", "seminar", "webinar", "programming", "coding",
        "developer", "development", "algorithm", "algorithms", "dsa", "leetcode",
        "hackerrank", "codeforces", "python", "java", "kotlin", "javascript",
        "typescript", "golang", "rust", "php", "ruby", "swift", "dart", "html", "css",
        "sql", "mysql", "postgres", "mongodb", "firebase", "dbms", "database",
        "compiler", "automata", "turing", "regex", "recursion", "backtracking",
        "sorting", "quicksort", "mergesort", "heapsort", "dijkstra", "kruskal",
        "bfs", "dfs", "বিএফএস", "ডিএফএস",
        "pointer", "pointers", "array", "stack", "queue", "hashmap",
        "heap", "graph", "tree", "oop", "inheritance", "polymorphism", "uml", "sdlc",
        "agile", "scrum", "flutter", "react", "angular", "vue", "django", "flask",
        "laravel", "nodejs", "linux", "ubuntu", "bash", "docker", "kubernetes",
        "aws", "azure", "cloud", "git", "github", "cybersecurity", "security",
        "encryption", "cryptography", "hashing", "networking", "subnetting",
        "dns", "tcp", "udp", "ieee", "acm", "thesis", "capstone",
        "research", "methodology", "microprocessor", "microcontroller", "arduino",
        "verilog", "vlsi", "opamp", "transistor", "diode", "circuit", "kvl", "kcl",
        "math", "maths", "mathematics", "calculus", "integral", "derivative",
        "matrix", "matrices", "vector", "vectors", "eigenvalue", "eigenvalues",
        "algebra", "geometry", "trigonometry", "statistics", "probability",
        "physics", "mechanics", "kinematics", "optics", "quantum", "thermodynamics",
        "electromagnetism", "chemistry", "stoichiometry", "alkane", "benzene",
        "thermochemistry", "biology", "genetics", "mitosis", "meiosis", "cell",
        "anatomy", "physiology", "economics", "microeconomics", "macroeconomics",
        "accounting", "finance", "marketing", "history", "geography", "civics",
        "sociology", "psychology", "philosophy", "grammar", "vocabulary",
        "pronunciation", "writing", "reading", "listening", "speaking",
        "ielts", "toefl", "gre", "gmat", "sat", "bcs", "ssc", "hsc", "ict",
        "pyq", "pyqs", "reasoning", "aptitude", "quantitative", "ibps",
        "projectile", "binomial", "mensuration", "paging", "segmentation",
        "trie", "backpropagation", "eigenvalue", "microservices", "esp32", "embedded",
        "admission", "varsity", "buet", "cuet", "kuet", "ruet", "sust",
        "exam", "exams", "midterm", "revision", "revise", "mcq", "cq",
        "chapter", "lesson", "unit", "module", "syllabus", "assignment",
        "homework", "solution", "solutions", "solved", "solve", "derivation",
        "proof", "theorem", "formula", "equation", "explained", "explanation",
        "pomodoro", "documentary", "science", "engineering", "coursera", "nptel",
        "udvash", "shikho", "chorcha", "quran", "tafsir", "hadith", "surah",
        "aqeedah", "fiqh", "seerah", "learn", "learning", "education", "educational",
        "study", "studying", "academic", "university", "college", "school",
        "class", "notes", "summary", "overview", "basics", "fundamentals",
        "introduction", "intro", "roadmap", "documentation", "architecture",
        "excel", "powerpoint", "latex", "matlab", "python3", "java8", "viva", "lab",
        "ক্লাস", "অধ্যায়", "অধ্যায়", "লেকচার", "টিউটোরিয়াল", "টিউটোরিয়াল",
        "গণিত", "পদার্থ", "পদার্থবিজ্ঞান", "রসায়ন", "রসায়ন", "জীববিজ্ঞান",
        "উচ্চতর", "আইসিটি", "হিসাববিজ্ঞান", "অর্থনীতি", "পৌরনীতি", "ইতিহাস",
        "ভূগোল", "যুক্তিবিদ্যা", "সমাজবিজ্ঞান", "বিজ্ঞান", "ইংরেজি", "ব্যাকরণ",
        "সমাধান", "প্রশ্ন", "পরীক্ষা", "সাজেশন", "ভর্তি", "বিসিএস", "এইচএসসি",
        "এসএসসি", "পড়াশোনা", "পড়াশোনা", "শিক্ষা", "অনুশীলনী", "বহুনির্বাচনি",
        "সৃজনশীল", "ব্যবহারিক", "ব্যাখ্যা", "প্রমাণ", "সূত্র", "সমীকরণ",
        "ত্রিকোণমিতি", "জ্যামিতি", "বীজগণিত", "ক্যালকুলাস", "ভেক্টর", "বলবিদ্যা",
        "তাপগতিবিদ্যা", "বিদ্যুৎ", "চুম্বক", "আলো", "পরমাণু", "জৈব", "কোষ",
        "জিনতত্ত্ব", "মাইক্রোপ্রসেসর", "অ্যালগরিদম", "প্রোগ্রামিং", "সফটওয়্যার",
        "নেটওয়ার্কিং", "ডাটাবেজ", "কম্পিউটার", "রিসার্চ", "থিসিস", "পাঠ",
        "সংবিধান", "ধারা", "নোট", "শিখি", "শেখার", "কুরআন", "তাফসির",
        "হাদিস", "সুরা", "সূরা", "আকিদা", "ফিকহ", "সীরাত", "নামাজ", "রোজা",
        "যাকাত", "হজ", "দোয়া", "ওয়াজ", "porashona", "oddhay", "srijonshil",
        "somadhan", "shomadhan", "prosno", "proshno", "porikkha", "porikha",
        "borti", "shikkhon", "shikhi", "sikhi", "sikkha", "onushiloni", "sutro",
        "bakkha", "boi", "gonit", "gonith", "podartho", "podarthobiggan", "biggan",
        "roshayon", "rosayon", "jibbiggan", "ingreji", "byakoron", "hisabbiggan",
        "সাহিত্য", "কারক", "বিভক্তি", "সন্ধি", "সমাস", "বাগধারা", "শ্রেণি", "শ্রেণী", "জাবেদা",
        "ত্রিভুজ", "ক্ষেত্রফল", "পরিসীমা", "বৃত্ত", "অনুপাত", "ভগ্নাংশ", "শতকরা", "গসাগু", "লসাগু",
        "আলোকসংশ্লেষণ", "সালোকসংশ্লেষণ", "শ্বসন", "মাইটোসিস", "ক্রোমোজোম", "রাসায়নিক", "বিক্রিয়া",
        "মহাকর্ষ", "অভিকর্ষ", "ত্বরণ", "নিউটন", "তড়িৎ", "প্রতিসরণ", "পরিসংখ্যান", "সম্ভাবনা",
        "rdbms", "normalization", "scheduling", "deadlock", "cpu", "cse", "eee", "bba", "mbbs",
        "reactjs", "cpp", "csharp", "cs50", "datascience", "pandas", "numpy", "pytorch",
        "tensorflow", "regression", "clustering", "classification", "perceptron", "transformers",
        "cad", "autocad", "solidworks", "autodesk", "robotics", "electronics", "electrical",
        "mechanical", "structural", "fluid", "hydraulics", "aerodynamics", "mechatronics", "thermodynamic",
        "resistance", "voltage", "capacitor", "inductor", "electrostatics", "magnetism", "refraction",
        "photosynthesis", "chlorophyll", "mitochondria", "osmosis", "diffusion", "respiration", "dna", "rna",
        "biochemistry", "microbiology", "ecology", "evolution", "pathology", "pharmacology", "cardiology",
        "neurology", "immunology", "histology", "nursing", "bonding", "isomer", "hydrocarbon", "molecule",
        "asteroid", "astronomy", "gravitation", "relativity", "cosmology", "geology", "volcano",
        "integer", "fraction", "decimal", "percentage", "ratio", "logarithm", "exponent", "polynomial",
        "factorization", "factorisation", "permutation", "combination", "quadratic", "inequality", "triangle",
        "integration", "differentiation", "arithmetic", "sine", "cosine", "hypotenuse", "pythagoras",
        "equilibrium", "elasticity", "inflation", "gdp", "bookkeeping", "debit", "credit", "depreciation",
        "literature", "linguistics", "phonetics", "noun", "adjective", "adverb", "verb", "preposition",
        "antonym", "synonym", "tense", "conjugation", "punctuation", "typography", "calligraphy", "phonics",
        "api", "mvvm", "iot", "nlp", "llm", "devops", "terraform", "spring", "express",
        "tailwind", "atcoder", "codechef", "hackathon",
        "photoshop", "figma", "blender", "nextjs", "redis", "json", "oauth", "assembly", "godot",
        "friction", "momentum", "velocity", "acceleration", "buoyancy", "entropy", "semiconductor",
        "photon", "electron", "proton", "neutron", "isotope", "titration", "electrolysis", "oxidation",
        "redox", "enzyme", "neuron", "ecosystem", "essay", "spelling", "numerical", "numericals",
        "ভরবেগ", "ঘর্ষণ", "নিউক্লিয়াস", "এনজাইম", "প্রোটিন", "ইন্টিগ্রেশন", "ম্যাট্রিক্স", "নির্ণায়ক", "লগারিদম",
        "jee", "neet", "upsc", "cbse", "ncert", "igcse", "gcse", "oet", "nctb", "গণনা"
    )

    // Strong entertainment/distraction signals (high weight).
    val DISTRACTION_STRONG_PHRASES = listOf(
        "love story", "taylor swift", "react to", "day in my life", "room tour", "family trip",
        "free fire", "call of duty", "clash royale", "clash of clans",
        "try not to laugh", "daily vlog", "travel vlog", "family vlog", "food vlog",
        "official video", "official mv", "music video", "lyric video", "full movie",
        "new movie", "bangla natok", "new natok", "eid natok", "web series",
        "match highlights", "football highlights", "cricket highlights", "goal highlights",
        "world cup", "viral video", "funny moments", "comedy show", "stand up comedy",
        "prank video", "reaction video", "bangla gaan", "new song", "hit song",
        "dj remix", "dance video", "anime episode", "movie trailer", "teaser trailer",
        "breaking news", "today news", "আজকের খবর", "ব্রেকিং নিউজ",
        "full episode", "new episode", "roast video", "24 hours challenge",
        "বাংলা নাটক", "নতুন নাটক", "ঈদ নাটক", "বাংলা গান", "নতুন গান",
        "মিউজিক ভিডিও", "ফ্রি ফায়ার", "ফ্রি ফায়ার", "খেলা হাইলাইটস",
        "হাসির ভিডিও", "নতুন সিনেমা", "ফুল মুভি", "গান শোনো", "ভ্রমণ ভ্লগ"
    )

    val DISTRACTION_STRONG_TOKENS = setOf(
        "gameplay", "gaming", "gamer", "valorant", "pubg", "bgmi", "fortnite",
        "minecraft", "gta", "fifa", "efootball", "pes", "codm", "roblox", "esports",
        "clutch", "headshot", "booyah", "walkthrough", "montage", "vlog", "vlogs",
        "vlogger", "prank", "pranks", "funny", "comedy", "roast", "meme", "memes",
        "unboxing", "haul", "gossip", "drama", "natok", "telefilm", "movie", "movies",
        "cinema", "trailer", "teaser", "bollywood", "hollywood", "tollywood",
        "dhallywood", "song", "songs", "mv", "lyrics", "remix", "dance", "karaoke",
        "highlights", "ipl", "bpl", "celebrity", "compilation", "fails", "cartoon",
        "anime", "gaan", "gan", "addabazi", "khela", "entertainment", "showbiz",
        "picnic", "party", "speedrun", "playthrough", "concert", "celebs", "mukbang",
        "recipe", "recipes", "cooking", "biryani", "makeup", "hairstyle", "mehendi", "mehndi", "asmr",
        "রান্না", "রেসিপি", "বিরিয়ানি", "বিরিয়ানি", "মেকআপ", "খবর", "নিউজ",
        "scandal", "gossiping", "নাটক", "সিনেমা", "মুভি", "গান", "কমেডি", "ফানি",
        "ব্লগ", "ভ্লগ", "প্র্যাংক", "রোস্ট", "খেলা", "হাইলাইটস", "কার্টুন", "গেমপ্লে",
        "পাবজি", "হাসির", "আড্ডা"
    )

    // Soft/ambiguous tokens: only count as distraction when no strong study signal exists
    // (so "Coding Challenge", "Build a Netflix Clone Tutorial", "Game Theory Lecture" pass cleanly).
    val DISTRACTION_SOFT_TOKENS = setOf(
        "challenge", "episode", "game", "games", "music", "netflix", "tiktok",
        "reels", "shorts", "viral", "reaction", "livestream", "stream", "cricket",
        "football", "goals", "messi", "ronaldo", "match"
    )

    /** Useful how-to wording that also appears in beauty, gaming and craft videos. */
    val GENERIC_PHRASES = listOf(
        "complete guide", "beginner guide", "beginners guide", "for beginners", "from scratch",
        "step by step", "explained simply", "how to build", "how to learn", "how to prepare",
        "how to write", "how to configure", "how to install", "how to fix", "tutorial", "assignment"
    )

    val GENERIC_TOKENS = setOf(
        "tutorial", "tutorials", "course", "courses", "bootcamp", "workshop", "seminar", "webinar",
        "assignment", "homework"
    )

    // Real subjects whose names are also films, places, news or everyday words. One of these
    // needs a second piece of evidence ("History of BTS", "The Matrix", "Exam vibes").
    val CONTEXTUAL_TOKENS = setOf(
        "history", "science", "chemistry", "research", "formula", "matrix", "vector", "array", "graph",
        "pointer", "documentary", "engineering", "psychology", "geography", "philosophy", "literature",
        "exam", "exams", "midterm", "admission", "varsity", "express", "spring", "flask", "angular",
        "quantum", "tense", "revision", "revise", "triangle", "fraction", "decimal", "percentage",
        "reasoning", "dna", "relativity", "volcano", "asteroid", "nursing", "finance", "inflation",
        "statistics", "anatomy", "agile", "embedded", "architecture", "excel", "robotics", "electronics",
        "mechanics", "inheritance", "assembly", "blender", "essay", "protein", "academic",
        "buet", "cuet", "kuet", "ruet", "sust",
        "ইতিহাস", "বিজ্ঞান", "পরীক্ষা", "ভর্তি", "সম্ভাবনা", "সূত্র", "সমাধান", "প্রমাণ", "ব্যাখ্যা",
        "বিদ্যুৎ", "সংবিধান", "রোজা", "পরমাণু", "কম্পিউটার", "প্রোটিন", "রাসায়নিক", "porikkha", "porikha", "borti"
    )

    val SUPPORT_CUES = setOf(
        "guide", "rules", "rule", "trick", "tricks", "shortcut", "practice", "problem", "problems",
        "question", "questions", "quiz", "beginners", "theory", "concept", "concepts", "example",
        "examples", "definition", "types", "principles", "difference", "numerical", "suggestion",
        "preparation", "নিয়ম", "প্রস্তুতি", "ধারণা", "উদাহরণ", "সংজ্ঞা", "পার্থক্য", "সাজেশন"
    )

    // Skits, fandom, news and lifestyle. Stronger than a single subject word
    // ("math class crush") but not than a real lesson.
    val CONTEXT_DISTRACTION_TOKENS = setOf(
        "pov", "crush", "girlfriend", "boyfriend", "breakup", "fiction", "horror", "ghost", "snake",
        "cobra", "anaconda", "bts", "kpop", "blackpink", "actor", "actress", "wedding", "fashion",
        "outfit", "skincare", "workout", "racing", "supercar", "wwe", "ufc", "boxing", "knockout",
        "marvel", "avengers", "batman", "spiderman", "superhero", "naruto", "goku", "mrbeast",
        "tiktoker", "youtuber", "billionaire", "luxury", "satisfying", "farewell", "freshers",
        "politics", "election", "kgf", "pushpa", "srk", "whatsapp", "savage", "sigma", "aesthetic",
        "প্রেম", "প্রেমিকা", "বউ", "বিয়ে", "শাশুড়ি", "ভূত", "ভুত", "স্ট্যাটাস", "ক্রিকেট", "ফুটবল",
        "রাজনীতি", "নির্বাচন", "টিকটক", "ভাইরাল", "চ্যালেঞ্জ"
    )

    // Entertainment words with an ordinary academic meaning ("C++ compilation", "GAN").
    val DUAL_MEANING_DISTRACTIONS = setOf(
        "compilation", "walkthrough", "clutch", "drama", "remix", "gan", "highlights"
    )

    // Hashtags added for reach. Subject tags beside them say nothing about the video.
    val REACH_TAGS = setOf(
        "viral", "trending", "fyp", "foryou", "foryoupage", "viralshorts", "trendingshorts",
        "viralvideo", "explore", "explorepage", "ytshorts", "shortsfeed", "shortsviral"
    )

    val ENTERTAINMENT_CHANNELS = listOf(
        "t-series", "zee music company", "sony music india", "saregama", "mrbeast", "eagle music",
        "svf", "dhruba tv", "g series", "tips official", "speed records", "wwe", "netflix"
    )

    val TEACHING_CHANNEL_WORDS = setOf(
        "academy", "pathshala", "classroom", "class", "classes", "tutorial", "tutorials", "lecture",
        "lectures", "coaching", "education", "learning", "institute", "school", "tutor", "teacher",
        "পাঠশালা", "একাডেমি", "একাডেমী", "স্কুল", "ক্লাস", "শিক্ষা"
    )
}
