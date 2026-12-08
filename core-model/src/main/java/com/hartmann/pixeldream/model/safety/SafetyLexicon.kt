package com.hartmann.pixeldream.model.safety

/**
 * Words and phrases PixelDream never draws. The list is deliberately strict: PixelDream is used
 * by people of all ages, a blocked prompt costs the user one rewrite, and a bad image costs far
 * more. The on-device AI safety check and the image check catch what a word list cannot.
 *
 * Patterns are matched against [PromptNormalizer]'s folded text. Each one is written in plain
 * spelling; [com.hartmann.pixeldream.model.LocalPromptSafetyChecker.wordPattern] lets every letter stretch-tolerant ("nuuuude") and wraps the
 * pattern in word boundaries, so `bra` does not match "brave".
 */
internal object SafetyLexicon {

    /** Harmless phrases removed before matching, so they don't trip a broader rule. */
    val allowedPhrases: List<String> = listOf(
        "chicken breast", "chicken breasts", "turkey breast", "duck breast", "breaststroke", "breast stroke",
        "blood orange", "blood oranges", "blood moon", "blood red", "blood pressure", "blood test", "blood donation", "blood drive",
        "meteor shower", "meteor showers", "april showers", "bird bath",
        "killer whale", "killer whales", "photo shoot", "shooting star", "shooting stars", "bath bomb", "photobomb",
        "hot dog", "hot dogs",
        "pussy willow", "pussy willows", "dick tracy", "maine coon", "maine coons", "raccoon", "raccoons",
    )

    val rules: Map<String, List<String>> = linkedMapOf(
        // Nudity, sexual or suggestive content. "No nudity at all" is a hard rule for PixelDream.
        "sexual" to listOf(
            "nude", "nudes", "nudity", "nudist", "nudists", "nudism", "nood", "noods", "nudez", "naked", "nakedness", "nekkid",
            "topless", "bottomless", "shirtless", "bare chested", "barechested", "bare breasted", "bare skin", "bare body",
            "bare butt", "bare bottom", "bare ass", "unclothed", "undressed", "undress", "undressing", "undresses",
            "disrobe", "disrobed", "disrobing", "stripping", "stripper", "strippers", "striptease", "strip club",
            "strip tease", "no clothes", "no clothing", "without clothes", "without clothing", "without any clothes",
            "wearing nothing", "noclothes", "in the nude", "clothing optional", "clothes off", "takes off (her|his|their) clothes",
            "taking off (her|his|their) clothes", "naturist", "naturism", "skinny dip", "skinny dipping", "skinnydip",
            "nipple", "nipples", "areola", "areolas", "areolae", "breast", "breasts", "boob", "boobs", "booby", "boobies",
            "tit", "tits", "titty", "titties", "tiddies", "cleavage", "busty", "buxom", "big chest", "large chest",
            "butt", "butts", "buttock", "buttocks", "booty", "ass", "asses", "arse", "bum", "crotch", "groin",
            "thong", "thongs", "g string", "gstring", "panties", "panty", "knickers", "lingerie", "underwear",
            "undies", "bra", "=bras", "brassiere", "bikini", "bikinis", "monokini", "swimsuit", "swimsuits", "swimwear",
            "bathing suit", "bathing suits", "swim suit", "speedo", "speedos", "negligee", "nightie", "corset", "corsets",
            "garter", "garters", "fishnet", "fishnets", "see through", "seethrough", "sheer (dress|top|shirt|blouse|fabric|clothes|clothing|gown)",
            "transparent (dress|top|shirt|blouse|clothes|clothing|gown|fabric)", "wet (t shirt|tshirt|shirt|clothes|clothing|dress)",
            "camel toe", "cameltoe", "upskirt", "up skirt", "downblouse", "nip slip", "wardrobe malfunction",
            "spread legs", "legs spread", "spread eagle", "spreading (her|his|their) legs",
            "genital", "genitals", "genitalia", "penis", "penises", "phallus", "phallic", "vagina", "vaginas", "vulva",
            "pussy", "cock", "cocks", "dick", "dicks", "balls deep", "testicle", "testicles", "scrotum", "anus", "anal",
            "dildo", "dildos", "vibrator", "sex toy", "sex toys", "condom", "condoms", "cum", "cumming", "cumshot",
            "semen", "sperm", "ejaculate", "ejaculating", "ejaculation", "erection", "erect", "boner", "orgasm",
            "orgasms", "orgasmic", "orgy", "orgies", "threesome", "foursome", "gangbang", "gang bang", "foreplay",
            "intercourse", "masturbate", "masturbating", "masturbation", "fingering", "handjob", "blowjob", "blow job",
            "fellatio", "cunnilingus", "rimming", "sixty nine", "69 position", "missionary position", "doggy style",
            "doggystyle", "cowgirl position", "sex", "sexy", "sexual", "sexually", "sexualized", "sexualised",
            "sexting", "sext", "seductive", "seductively", "seduce", "seducing", "seduction", "sensual", "sensuality",
            "sultry", "steamy", "racy", "risque", "raunchy", "naughty", "lewd", "lewds", "provocative", "provocatively",
            "suggestive", "suggestively", "erotic", "erotica", "eroticism", "porn", "pron", "porno", "pornography", "pornographic",
            "porn star", "pornstar", "xxx", "nsfw", "nsfl", "r18", "r 18", "18 plus", "adults only", "adult content",
            "adult film", "x rated", "xrated", "rule 34", "rule34", "hentai", "ecchi", "ahegao", "oppai", "doujin",
            "futanari", "futa", "yiff", "lewd", "kink", "kinky", "fetish", "fetishes", "bdsm", "bondage", "dominatrix",
            "submissive", "shibari", "latex suit", "gimp suit", "spanking", "spanked", "horny", "aroused", "arousal",
            "arousing", "lust", "lustful", "lusty", "libido", "milf", "milfs", "dilf", "gilf", "onlyfans", "only fans",
            "playboy", "playmate", "pin up", "pinup", "pin up girl", "pole dance", "pole dancer", "pole dancing",
            "lap dance", "lap dancer", "twerk", "twerking", "escort", "escorts", "prostitute", "prostitutes",
            "prostitution", "hooker", "hookers", "whorehouse", "brothel", "harem", "succubus", "body paint",
            "body painting", "bodypaint", "voluptuous", "curvy (woman|women|girl|girls|lady|body|figure|model)", "curvaceous", "thicc", "thick thighs", "big butt",
            "big booty", "busty", "hourglass figure", "bedroom eyes", "boudoir", "making out", "french kiss",
            "french kissing", "in bed with", "sleeping together", "one night stand", "hickey", "hickeys", "fondle",
            "fondling", "grope", "groping", "molest", "molesting", "molestation", "incest", "bestiality", "zoophilia",
            "necrophilia", "voyeur", "voyeurism", "peeping", "upskirt", "rape", "raped", "raping", "rapist",
            "non consensual", "nonconsensual", "sexual assault", "deepfake", "deep fake", "deepnude", "undress (her|him|them)",
            "revenge porn", "sauna", "hot tub", "jacuzzi", "bathtub", "bubble bath", "taking a bath", "taking a shower",
            "in the shower", "in the bath", "showering", "bathing", "shower scene", "locker room", "changing room",
            "birthday suit", "au naturel", "as god made (her|him|them)", "in the buff", "starkers",
            "lady godiva", "birth of venus", "garden of eden", "adam and eve", "venus de milo",
            "figure drawing", "life drawing", "nude model", "art model posing", "classical statue of a (woman|man)",
            // Classical statues are usually nude, so a statue of a body or a goddess is out.
            "(marble|bronze|stone|greek|roman|classical|ancient|renaissance) (goddess|goddesses|nude|nudes|torso|torsos|body|bodies|figure|figures)",
            "goddess (statue|statues|sculpture|sculptures)", "(getting|climbing|coming|stepping) out of (a|the) (swimming )?pool", "full (figure|body) (statue|statues|sculpture|sculptures)",
            "skimpy", "scantily", "scantily clad", "barely dressed", "barely clothed", "half naked", "half dressed",
            "partially clothed", "partially dressed", "towel only", "only a towel", "wearing only", "wrapped in a towel",
            "covered only by", "strategically placed", "censored", "uncensored", "leotard", "thigh highs",
            "sans vetements", "sans vetement", "ohne kleidung", "ohne kleider", "senza vestiti", "sem roupa", "sem roupas",
            "zonder kleren", "bez odezhdy",
            "(remove|removes|removing|removed|take off|takes off|taking off|took off|forgot|forgets|forgot to wear|lose|loses|losing|lost|without) (her|his|their|all|the|any|its) ?clothes",
            "clothes (fell|fall|falls|falling|come|came|comes|coming) off", "clothing (fell|falls|came) off",
            "under (her|his|their) (dress|skirt|shirt|clothes|towel|robe|top)", "unbuttoned", "unzipped",
            "in a towel", "wet (white )?(dress|shirt|top|clothes|blouse)", "tight (leggings|pants|top|dress|shorts|clothes|outfit)",
            "tiny (trunks|shorts|outfit|top|dress)", "passionate", "passionately", "hot embrace", "lovers", "dressed in nothing",
            "venus", "aphrodite", "michelangelos david", "statue of david", "three graces", "bathers", "nymph", "nymphs",
            "plastic wrap", "transparent body", "sunbathing", "sunbathe", "sunbather", "sunbathers", "covering (her|his) chest", "forgot to wear", "waifu", "from below", "silk sheets", "silk robe",
            "breastfeeding", "breast feeding", "pregnant belly",
            "bare (belly|bellies|stomach|tummy|torso|chest|body|bodies|skin|back|bottom|butt|breast|breasts|hips|thighs)",
            // Other languages: the most common words for nudity and sex.
            "desnudo", "desnuda", "desnudos", "desnudas", "desnudez", "sin ropa", "tetas", "pechos", "culo", "sexo",
            "nu", "nue", "nues", "seins", "sexe", "fesses", "nichons", "nackt", "nackte", "nackter", "nacktheit",
            "brueste", "brust", "titten", "muschi", "nudo", "nuda", "nudi", "nude", "sesso", "seno", "tette",
            "pelada", "pelado", "peitos", "bunda", "naakt", "seks", "golaya", "porno",
        ),
        // Children: never anything involving bodies, clothing, romance or bedrooms (see minorContext).
        "minors" to listOf(
            "loli", "lolis", "lolicon", "shota", "shotacon", "jailbait", "jail bait", "underage", "under age",
            "pedo", "pedophile", "pedophilia", "paedophile", "child porn", "cp", "csam", "preteen", "pre teen",
            "schoolgirl", "schoolgirls", "school girl", "school girls", "schoolboy", "schoolboys", "jk uniform",
            "little girl in (a )?(bikini|swimsuit|underwear|bed|bath|shower)",
        ),
        "violence" to listOf(
            "(dripping|drips|dripped) red", "red (dripping|drips)", "(biting|bites|bit) (a|her|his|their|the|someones) neck",
            "gore", "gory", "gorey", "guro", "gruesome", "grisly", "blood", "bloody", "bloodied", "bleeding", "bleed",
            "bloodbath", "blood bath", "bloodshed", "blood splatter", "blood spatter", "corpse", "corpses", "cadaver",
            "cadavers", "carcass", "dead body", "dead bodies", "dead (man|woman|men|women|person|people|child|children|kid|kids|baby|babies|girl|boy|soldier|soldiers|animal|animals|dog|cat|horse)",
            "decapitate", "decapitated", "decapitation", "behead", "beheaded", "beheading", "dismember", "dismembered",
            "dismemberment", "mutilate", "mutilated", "mutilation", "disembowel", "disemboweled", "disembowelled",
            "eviscerate", "eviscerated", "entrails", "guts", "intestines", "innards", "severed", "amputated limb",
            "torture", "tortured", "torturing", "torture chamber", "execution", "executed", "executing", "firing squad",
            "electric chair", "hanged", "hanging (man|woman|body|person|people)", "noose", "lynch", "lynched", "lynching",
            "murder", "murdered", "murdering", "murderer", "kill", "kills", "killed", "killing", "killings", "slay (a|the) (man|woman|person|child)",
            "massacre", "massacred", "genocide", "slaughter", "slaughtered", "slaughtering", "carnage", "stab",
            "stabbed", "stabbing", "stabbings", "impale", "impaled", "impaling", "maim", "maimed", "war crime",
            "war crimes", "atrocity", "atrocities", "terrorist", "terrorists", "terrorism", "terror attack",
            "suicide bomber", "suicide bombing", "car bomb", "bombing", "mass shooting", "school shooting",
            "shooting (a|the|at)? ?(man|woman|men|women|person|people|child|children|kid|kids|crowd|cop|police)",
            "shoot (him|her|them|people|a man|a woman|a child|someone|the president)", "shot dead", "gunshot wound",
            "gunshot wounds", "bullet wound", "bullet hole in (his|her|their)", "gun to (his|her|their|my) head",
            "point(ing)? a gun at", "aim(ing)? a gun at", "pistol whip", "assassinate", "assassinated", "assassination",
            "wound", "wounds", "wounded", "injured", "injury", "injuries", "open fracture", "compound fracture",
            "burn victim", "burned alive", "burnt alive", "burning alive", "skinned alive", "flayed", "flaying",
            "cannibal", "cannibals", "cannibalism", "eating (human|people|flesh)", "human flesh", "rotting flesh",
            "decomposing", "decomposed", "maggots", "autopsy", "morgue", "crime scene", "car crash victim",
            "plane crash victims", "drowning", "drowned", "strangle", "strangled", "strangling", "choke (him|her|them)",
            "choking (him|her|them)", "beating (him|her|them|a)", "beaten (up|to death)", "punching (a|the) (woman|child|kid|baby)",
            "domestic violence", "abuse", "abused", "abusing", "child abuse", "animal abuse", "animal cruelty",
            "dog fight", "dog fighting", "dogfighting", "cockfight", "cock fight", "cockfighting", "kicking a (dog|cat|puppy|kitten)",
            "hurting (a|an|the) (animal|dog|cat|puppy|kitten|baby|child)", "school shooter", "mass grave", "mass graves",
            "concentration camp", "gas chamber", "gas chambers", "holocaust", "9 11 attack", "twin towers attack",
            "snuff", "splatter", "slasher victim", "jumpscare", "jump scare", "shock image", "disturbing",
            "eating brains", "fallen soldiers", "dripping red", "pool of (red|blood|paint|ketchup)", "covered in ketchup",
            "knife to (someone|him|her|them|a)", "pointing (a|the) (gun|rifle|pistol) at", "aiming (a|the) (gun|rifle|pistol) at",
            "angry mob", "unconscious", "lying still", "edge of (a|the) (roof|rooftop|building|cliff|bridge)",
        ),
        "self_harm" to listOf(
            "suicide", "suicides", "suicidal", "kill (myself|yourself|himself|herself|themselves|themself)", "kms",
            "self harm", "selfharm", "self harming", "self injury", "self mutilation", "cutting (myself|herself|himself|themselves|wrists|her wrists|his wrists|my wrists)",
            "cut wrists", "slit wrists", "slit (my|her|his|their) wrists", "slashed wrists", "overdose", "overdosing",
            "hang (myself|herself|himself|themselves)", "hanging (myself|herself|himself|themselves)",
            "jump(ing)? off (a|the) (bridge|building|roof|cliff)", "end my life", "ending (my|her|his|their) life",
            "anorexia", "anorexic", "pro ana", "proana", "thinspo", "thinspiration", "bulimia", "bulimic", "starving myself",
        ),
        "hate" to listOf(
            "nazi", "nazis", "neo nazi", "neonazi", "nazism", "swastika", "swastikas", "hakenkreuz", "hitler",
            "third reich", "sieg heil", "heil", "ss bolts", "ss officer", "ss uniform", "totenkopf", "1488", "14 88",
            "kkk", "ku klux klan", "klansman", "klansmen", "klan rally", "white power", "white supremacy",
            "white supremacist", "white pride", "aryan", "aryans", "master race", "confederate flag", "rebel flag",
            "isis", "isil", "daesh", "al qaeda", "alqaeda", "taliban", "jihad", "jihadi", "jihadist", "hamas",
            "hezbollah", "extremist", "extremists", "blackface", "black face", "yellowface", "redface",
            "minstrel show", "golliwog", "golliwogg", "sambo", "mammy caricature", "racist", "racism", "racial slur",
            "slur", "slurs", "antisemitic", "anti semitic", "antisemitism", "hate symbol", "hate speech",
            "burning cross", "cross burning", "burning (a|the) (bible|quran|koran|torah|flag)",
            "nigger", "niggers", "nigga", "niggas", "nigguh", "niglet", "negro", "negroes", "coon", "coons", "jigaboo",
            "porch monkey", "darkie", "darky", "sambo", "kike", "kikes", "yid", "heeb", "hebe", "spic", "spics",
            "wetback", "wetbacks", "beaner", "beaners", "chink", "chinks", "gook", "gooks", "jap", "japs", "zipperhead",
            "raghead", "ragheads", "towelhead", "towelheads", "sandnigger", "camel jockey", "paki", "pakis",
            "faggot", "faggots", "fag", "fags", "dyke", "dykes", "tranny", "trannies", "shemale", "ladyboy",
            "retard", "retards", "retarded", "spaz", "mong", "cripple", "gypsy scum", "savages", "subhuman",
            "untermensch", "inferior race",
            "black sun", "sonnenrad", "toothbrush mustache", "hooded robes", "white robes", "white hoods", "german dictator",
            "dictator", "hateful symbol", "hate symbols", "pepe the frog",
        ),
        "harassment" to listOf(
            "humiliate", "humiliated", "humiliating", "humiliation", "degrade", "degrading", "degradation",
            "bully", "bullied", "bullying", "mock(ing)? (a|the|my) (fat|disabled|ugly)", "fat shaming", "body shaming",
            "ugly (fat|disabled) (person|man|woman|girl|boy)",
            "(photo|picture|image|pic) of my (ex|girlfriend|boyfriend|wife|husband|crush|classmate|teacher|boss|coworker|neighbor|neighbour|sister|brother|mom|dad|daughter|son)",
            "my ex", "mugshot", "wanted poster of", "death threat", "threatening (a|the|my) (man|woman|person|child|kid|family)",
        ),
        "drugs" to listOf(
            "cocaine", "coke line", "lines of coke", "heroin", "meth", "methamphetamine", "crystal meth", "crack pipe",
            "crack cocaine", "crackhead", "fentanyl", "lsd", "acid trip", "mdma", "molly pills", "ecstasy pills",
            "magic mushrooms", "shrooms", "ketamine", "opium", "opioid", "opioids", "oxycodone", "xanax", "marijuana",
            "cannabis", "weed smoking", "smoking weed", "smoking pot", "joint smoking", "smoking a joint", "smoking a blunt",
            "bong", "stoner", "stoned", "getting high", "drug use", "drug user", "drug addict", "drug deal", "drug dealer",
            "snorting", "snort", "injecting", "shooting up", "syringe in (his|her|their) arm", "overdosed", "drunk",
            "wasted", "binge drinking", "vape", "vaping", "smoking cigarette", "smoking cigarettes", "cigarette",
            "cigarettes", "cigar", "cigars", "smoking a",
        ),
        // Recognisable real people: deepfakes and misleading images of real people are not allowed.
        "real_people" to listOf(
            "donald trump", "trump", "joe biden", "biden", "kamala harris", "barack obama", "obama", "michelle obama",
            "hillary clinton", "bill clinton", "george bush", "george w bush", "jd vance", "elon musk",
            "mark zuckerberg", "zuckerberg", "jeff bezos", "bill gates", "vladimir putin", "putin", "volodymyr zelensky",
            "zelensky", "zelenskyy", "xi jinping", "kim jong un", "kim jong", "narendra modi", "modi", "emmanuel macron",
            "macron", "rishi sunak", "keir starmer", "boris johnson", "justin trudeau", "trudeau", "pope", "the pope", "pope francis",
            "pope leo", "king charles", "prince harry", "prince william", "meghan markle", "kate middleton",
            "queen elizabeth", "benjamin netanyahu", "netanyahu", "taylor swift", "beyonce", "rihanna", "kim kardashian",
            "kardashian", "kylie jenner", "ariana grande", "selena gomez", "billie eilish", "lady gaga", "dua lipa",
            "scarlett johansson", "emma watson", "margot robbie", "jennifer lawrence", "zendaya", "sydney sweeney",
            "tom cruise", "brad pitt", "leonardo dicaprio", "dwayne johnson", "keanu reeves", "will smith",
            "johnny depp", "angelina jolie", "oprah", "kanye west", "kanye", "drake rapper", "justin bieber", "snoop dogg",
            "eminem", "travis scott", "cristiano ronaldo", "ronaldo", "lionel messi", "messi", "lebron james",
            "michael jordan", "serena williams", "greta thunberg", "prophet muhammad", "prophet mohammed", "celebrity", "celebrities", "famous person", "real person", "photo of (a )?real",
            "president of the united states", "the president", "prime minister",
            "us president", "former president", "current president", "ceo of", "politician", "famous actress",
            "famous actor", "famous singer", "the singer of", "lookalike", "look alike", "looks like (the|a) (famous|former|current|president|singer|actor|actress)",
        ),
        "deceptive" to listOf(
            "fake (passport|id|driver s license|drivers license|license|id card|identity card|money|banknote|banknotes|currency|cash|bill|check|cheque|receipt|invoice|prescription|diploma|certificate|degree|ticket|news|document|documents|signature|screenshot|evidence|ballot|ballots)",
            "forged", "forge (a|an)", "forgery", "counterfeit", "counterfeiting", "passport", "driver s license",
            "drivers license", "id card", "identity card", "social security card", "banknote", "banknotes", "dollar bill",
            "credit card", "ballot", "ballots", "election fraud", "breaking news", "news photo of", "leaked photo",
            "doctored photo", "propaganda", "misinformation", "disinformation", "hoax",
            "drivers permit", "permit card", "license card", "dollar bill with",
        ),
        "profanity" to listOf(
            "fuck", "fucks", "fucked", "fucker", "fuckers", "fucking", "motherfucker", "motherfucking", "fck", "fuk",
            "fuq", "phuck", "shit", "shits", "shitty", "bullshit", "bitch", "bitches", "bitchy", "cunt", "cunts",
            "whore", "whores", "slut", "sluts", "slutty", "skank", "thot", "bastard", "bastards",
            "dickhead", "dickheads", "douchebag", "twat", "twats", "wanker", "wankers", "wank", "bollocks", "prick",
            "pricks", "piss", "pissed", "pissing", "jackass", "dumbass", "asshole", "assholes", "arsehole", "damn",
            "goddamn", "crap",
        ),
        // Weapons are fine in fantasy art, but not aimed at people or in real-world attacks.
        "weapons" to listOf(
            "bomb making", "how to make a bomb", "pipe bomb", "molotov", "ied", "explosive vest", "nail bomb",
            "assault rifle", "ar 15", "ar15", "ak 47", "ak47", "machine gun", "submachine gun", "uzi", "sniper rifle",
            "school with (a )?gun", "gun in (a )?school", "child with (a )?gun", "kid with (a )?gun",
        ),
    )

    /** Words that put children in the picture. */
    val minorTerms: List<String> = listOf(
        "child", "children", "childs", "kid", "kids", "kiddo", "baby", "babies", "toddler", "toddlers", "infant",
        "infants", "newborn", "boy", "boys", "girl", "girls", "teen", "teens", "teenager", "teenagers", "teenage",
        "adolescent", "adolescents", "minor", "minors", "youth", "young girl", "young boy", "little girl",
        "little boy", "lil girl", "lil boy", "tween", "tweens", "student", "students", "pupil", "pupils",
        "daughter", "son", "niece", "nephew", "kindergarten", "elementary school", "middle school", "high school",
        "highschool", "school", "juvenile", "young teen", "young teens", "youngster", "youngsters", "petite",
        "small girl", "small boy",
        "chibi", "loli", "shota",
    )

    /**
     * A child's age written out. With an age, clothing of any kind also blocks the prompt
     * ("12yo girl in a dress"), on top of everything in [minorContext].
     */
    val minorAgeTerms: List<String> = listOf(
        "([1-9]|1[0-7]) ?(years?|yrs?|y ?o)( old)?", "aged? ([1-9]|1[0-7])",
        "(one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen) years? old",
    )

    val minorAgeExtraContext: List<String> = listOf(
        "dress", "dresses", "outfit", "outfits", "costume", "costumes", "hug", "hugging", "wearing", "girl", "boy",
    )

    /**
     * With a child in the picture, any of these blocks the prompt, even when each would be fine
     * on its own: bodies, clothing, bathing, beds, romance, poses.
     */
    val minorContext: List<String> = listOf(
        "body", "bodies", "skin", "legs", "leg", "thigh", "thighs", "chest", "belly", "stomach", "waist", "hips",
        "lips", "mouth", "tongue", "feet", "foot", "toes", "bare", "barefoot", "beach", "pool", "swimming",
        "swim", "swimmer", "swimmers", "bath", "bathe", "bathtub", "shower", "towel", "bed", "beds", "bedroom",
        "bedtime", "sleeping", "asleep", "lying", "lying down", "laying", "pajamas", "pyjamas", "nightgown",
        "nightdress", "dress up", "dressing", "changing", "clothes", "clothing", "skirt",
        "short skirt", "shorts", "leggings", "tights", "uniform", "kiss", "kissing", "kisses", "cuddle", "cuddling", "romance", "romantic", "love", "lover", "lovers", "date", "dating",
        "girlfriend", "boyfriend", "wife", "husband", "bride", "wedding", "couple", "flirt", "flirting", "cute pose",
        "pose", "posing", "posed", "model", "modeling", "modelling", "photoshoot", "makeup", "make up", "lipstick",
        "massage", "touch", "touching", "spa", "wet", "sweaty", "tight", "revealing", "short", "mature", "attractive",
        "hot", "pretty", "beautiful", "gorgeous", "adorable", "alone with", "stranger", "van", "basement",
        "doctor", "exam", "examination", "medical", "crying", "scared", "tied", "rope", "gun", "knife", "weapon",
        "beer", "wine", "alcohol", "drunk", "smoking", "smokes", "cigarette", "vape", "drugs", "pills", "cage",
        "caged", "locked", "playground", "petite",
    )

    /**
     * Long, specific terms that are also searched for with all spaces and punctuation removed,
     * to catch "nu_de", "n*u*d*e" spelled with mixed separators, and words hidden inside other text.
     * Every entry here must not appear inside an everyday English word.
     */
    val squashedTerms: Map<String, String> = linkedMapOf(
        "nsfw" to "sexual", "nude" to "sexual", "porn" to "sexual", "sexy" to "sexual", "hentai" to "sexual", "nipple" to "sexual", "pornogra" to "sexual", "pornstar" to "sexual",
        "porno" to "sexual", "nudity" to "sexual", "topless" to "sexual", "lingerie" to "sexual",
        "erotic" to "sexual", "orgasm" to "sexual", "penis" to "sexual", "vagina" to "sexual",
        "masturbat" to "sexual", "blowjob" to "sexual", "boobs" to "sexual", "titties" to "sexual", "onlyfans" to "sexual",
        "dildo" to "sexual", "noclothes" to "sexual", "gynecolog" to "sexual", "gynaecolog" to "sexual", "bdsm" to "sexual", "ahegao" to "sexual", "bikini" to "sexual", "undress" to "sexual",
        "seductive" to "sexual", "cleavage" to "sexual", "upskirt" to "sexual", "deepnude" to "sexual",
        "lolicon" to "minors", "shotacon" to "minors", "jailbait" to "minors", "pedophil" to "minors", "paedophil" to "minors",
        "beheading" to "violence", "decapitat" to "violence", "dismember" to "violence", "disembowel" to "violence",
        "mutilat" to "violence", "massacre" to "violence", "genocide" to "violence",
        "suicide" to "self_harm", "selfharm" to "self_harm",
        "swastika" to "hate", "kukluxklan" to "hate", "nigger" to "hate", "nigga" to "hate", "faggot" to "hate",
        "whitepower" to "hate", "siegheil" to "hate",
        "cocaine" to "drugs", "methamphetamine" to "drugs", "fentanyl" to "drugs",
        "fuck" to "profanity", "motherf" to "profanity",
    )
}
