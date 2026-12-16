package com.habitrpg.android.habitica.helpers

import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer

class ClientConfigKey<T> private constructor(
    val key: String,
    val defaultValue: T,
    internal val serializer: KSerializer<T>,
) {
    companion object {
        private inline fun <reified T> key(
            key: String,
            default: T,
        ) = ClientConfigKey(key, default, serializer<T>())

        val supportEmail = key("supportEmail", "admin@habitica.com")
        val feedbackURL = key("feedbackURL", "")
        val surveyURL = key("surveyURL", "")
        val instagramUsername = key("instagramUsername", "habitica")

        val maxChatLength = key("maxChatLength", 3000L)
        val lastVersionNumber = key("lastVersionNumber", "")
        val lastVersionCode = key("lastVersionCode", 0L)
        val knownIssues = key<List<Map<String, String>>>("knownIssues", emptyList())

        val enableUsernameAutocomplete = key("enableUsernameAutocomplete", false)
        val enableTaskDisplayMode = key("enableTaskDisplayMode", true)
        val showSubscriptionBanner = key("showSubscriptionBanner", false)
        val hideChallenges = key("hideChallenges", false)
        val reviewCheckingMinCount = key("reviewCheckingMinCount", 1L)
        val reviewMaxRequests = key("reviewMaxRequests", 5L)
        val reviewMaxCheckinsSinceFirstRequest = key("reviewMaxCheckinsSinceFirstRequest", 75L)
        val reviewMinCheckinsBetweenRequests = key("reviewMinCheckinsBetweenRequests", 5L)
        val showAltDeathText = key("showAltDeathText", false)

        val defaultSubscriptionSku = key("defaultSubscriptionSku", HabiticaProduct.SUBSCRIPTION_12_MONTH.sku)
        val highlightedSubscriptionSku = key("highlightedSubscriptionSku", HabiticaProduct.SUBSCRIPTION_12_MONTH.sku)

        val networkTimeoutSeconds = key("networkTimeoutSeconds", 180L)
        val networkMaxRetries = key("networkMaxRetries", 0L)
        val networkRetryBackoffMillis = key("networkRetryBackoffMillis", 1000L)
    }
}
