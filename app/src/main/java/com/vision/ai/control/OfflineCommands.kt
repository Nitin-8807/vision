package com.vision.ai.control

/** Phone control by fixed phrases: no internet, no model. Pure Kotlin parser. */
object OfflineCommands {
    data class Step(val action: String, val arg: String = "")
    private const val DO = "( karo| kar do| kar| do| करो| कर दो)?"
    private fun r(p: String) = Regex("^(?:$p)[.!।]*$", RegexOption.IGNORE_CASE)
    private val rules = listOf(
        "down" to r("(scroll( down)?|neeche( scroll)?|niche( scroll)?|नीचे( स्क्रॉल)?|scroll (neeche|niche)|next (reel|video|short)|agl[ai] (reel|video))$DO( jao)?"),
        "up" to r("(scroll up|upar( scroll)?|uper( scroll)?|ऊपर( स्क्रॉल)?|scroll upar|previous (reel|video|short)|pichl[ai] (reel|video))$DO( jao)?"),
        "left" to r("swipe left|left swipe$DO"),
        "right" to r("swipe right|right swipe$DO"),
        "back" to r("(go )?back|peeche( jao)?|wapas( jao)?|पीछे( जाओ)?"),
        "home" to r("(go )?home( screen)?( par| pe)?( jao)?|होम( पर जाओ)?"),
        "recents" to r("recents?( apps)?( kholo| dikhao)?"),
        "notifications" to r("(open )?notifications?( panel| kholo| dikhao)?"),
        "quick" to r("(open )?quick settings( kholo)?"),
        "lock" to r("lock( the)?( phone| screen)?$DO|phone lock$DO"),
        "screenshot" to r("(take )?(a )?screenshot( lo| le lo)?"),
        "power" to r("power (menu|dialog)( kholo)?"),
        "playpause" to r("(play|pause)( video| music| gaana)?$DO"),
        "next" to r("next (song|track|gaana)|agla gaana"),
        "previous" to r("previous (song|track|gaana)|pichla gaana"),
        "tapcenter" to r("tap( the)? (screen|center)|screen (par )?(tap|click)$DO"),
        "open" to r("(?:open|launch) (?!wi-?fi|bluetooth|settings)(.+)|(?!wi-?fi|bluetooth|settings)(.+?) (?:kholo|khol do|खोलो)"),
        "longpress" to r("long press (.+)|(.+?) (?:par|pe|पर) long press$DO"),
        "click" to r("(?:click|tap|press)(?: on)? (.+)|(.+?) (?:par |pe |ko |पर )?(?:click|tap|dabao|दबाओ|क्लिक)$DO"),
        "type" to r("(?:type|likho|लिखो) (.+)|(.+?) (?:likho|type karo|लिखो)")
    )

    private fun one(text: String): Step? {
        val t = text.trim()
        for ((action, rx) in rules) {
            val m = rx.find(t) ?: continue
            val arg = if (action in setOf("open", "longpress", "click", "type"))
                m.groupValues.drop(1).firstOrNull { it.isNotBlank() && !it.startsWith(" ") }.orEmpty() else ""
            return Step(action, arg.trim())
        }
        return null
    }

    /** "open youtube aur scroll karo" runs only if every part is understood. */
    fun parse(text: String): List<Step>? {
        val parts = text.split(Regex("\\s+(?:and then|then|aur phir|phir|aur|and|और|फिर)\\s+", RegexOption.IGNORE_CASE))
        val steps = parts.map { one(it) }
        return if (steps.all { it != null }) steps.filterNotNull() else one(text)?.takeIf { parts.size == 1 || it.action != "open" }?.let { listOf(it) }
    }
}
