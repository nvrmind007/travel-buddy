package com.travelmate.app.logic

/** Who is using the app. EXPLORER = anyone, free. MEMBER = an XPLORE client (or later a paying subscriber). */
enum class Tier { EXPLORER, MEMBER }

/**
 * EVERY GATEABLE FEATURE, IN ONE TABLE. This is the only place to edit to move a feature between Explorer (free) and Member.
 * memberOnly = true  -> needs an activation code.
 * memberOnly = false -> free for everyone.
 *
 * SAFETY RULE: SOS, EMERGENCY_NUMBERS and TAKE_ME_BACK must never be memberOnly. A unit test enforces this.
 */
enum class Feature(val title: String, val memberOnly: Boolean) {
    // ---- FREE (Explorer) ---------------------------------------------------------------------------------------------
    HOME("Home", false),
    TAKE_ME_BACK("Take me back", false),
    SOS("SOS", false),
    EMERGENCY_NUMBERS("Emergency numbers", false),
    CHAT_PHRASES("Chat and Phrases", false),
    CURRENCY("Currency", false),
    TIME("Time", false),
    PACKING("Packing", false),
    COUNTRY_ESSENTIALS("Country essentials", false),
    EXPENSES_BASIC("Personal expenses", false),
    DOCUMENTS("Documents (up to 5 for Explorer)", false),
    SANCTUARIES_GUIDE("Sanctuaries and seasonal guide", false),
    PLAN_YOUR_JOURNEY("Plan Your Journey and concierge contact", false),
    CURATED_PLANS("Curated trip plans (view)", false),

    // ---- MEMBER ONLY -------------------------------------------------------------------------------------------------
    SPEAK("Speak", true),
    TALK("Talk", true),
    CAMERA_TRANSLATE("Camera translate", true),
    NOTES("Notes", true),
    TRIP_PLANNER("Trip planner: saving and AI planning", true),
    NEARBY_DETAILS("Nearby details and notes", true),
    TRAVEL_GROUPS("Travel groups", true),
    EXPENSE_REPORTS("Expense headings, summary, report", true),
    INSIGHTS("Insights", true),
    EXPIRY_REMINDERS("Document expiry reminders", true),
    OFFLINE_MAPS("Offline map downloads", true),
    ITINERARY_DELIVERY("XPLORE itinerary delivery", true),
    PRIORITY_CONCIERGE("Priority member concierge", true),
}

object Membership {
    /** Documents an Explorer may keep. Members have no limit. */
    const val EXPLORER_DOC_LIMIT = 5

    fun allows(feature: Feature, tier: Tier): Boolean = !feature.memberOnly || tier == Tier.MEMBER

    /** The Explorer limit for a feature that is free but capped (null = no cap). */
    fun limit(feature: Feature): Int? = when (feature) {
        Feature.DOCUMENTS -> EXPLORER_DOC_LIMIT
        else -> null
    }

    /** The limit that applies to [tier] (members are never capped). */
    fun limit(feature: Feature, tier: Tier): Int? = if (tier == Tier.MEMBER) null else limit(feature)

    /** True when [count] items already fill the cap for [tier]. */
    fun atLimit(feature: Feature, tier: Tier, count: Int): Boolean = limit(feature, tier)?.let { count >= it } ?: false

    val freeFeatures: List<Feature> get() = Feature.values().filter { !it.memberOnly }
    val memberFeatures: List<Feature> get() = Feature.values().filter { it.memberOnly }

    /** A short, friendly reason shown instead of a locked feature. */
    fun lockedMessage(feature: Feature): String = when (feature) {
        Feature.SPEAK -> "Speak is part of XPLORE membership."
        Feature.TALK -> "Two-way Talk is part of XPLORE membership."
        Feature.CAMERA_TRANSLATE -> "Camera translate is part of XPLORE membership."
        Feature.NOTES -> "Notes are part of XPLORE membership."
        Feature.TRIP_PLANNER -> "Saving trips and AI planning are part of XPLORE membership."
        Feature.NEARBY_DETAILS -> "Place details and your own notes are part of XPLORE membership."
        Feature.TRAVEL_GROUPS -> "Travel groups are part of XPLORE membership."
        Feature.EXPENSE_REPORTS -> "Expense summaries and reports are part of XPLORE membership."
        Feature.INSIGHTS -> "Insights are part of XPLORE membership."
        Feature.EXPIRY_REMINDERS -> "Expiry reminders are part of XPLORE membership."
        Feature.OFFLINE_MAPS -> "Offline map downloads are part of XPLORE membership."
        Feature.ITINERARY_DELIVERY -> "Itinerary delivery to your phone is for XPLORE clients."
        Feature.PRIORITY_CONCIERGE -> "Priority concierge is for XPLORE members."
        Feature.DOCUMENTS -> "Explorer keeps up to $EXPLORER_DOC_LIMIT documents. Members have no limit."
        else -> "This is free for everyone."
    }
}
