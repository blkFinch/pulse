package com.blkfinch.pulse.data

import java.util.Locale

internal object DefaultEventTypes {
    val definitions = listOf(
        "6a65bf09-ba61-4cb4-bd0d-53889773171a" to "Meal",
        "44b2b91f-4e20-4acc-b45e-80ed0593d616" to "Gym / workout",
        "b5493210-963b-4d43-81d2-f7a3f8595b36" to "Ejaculation",
        "0fe5561d-de5d-4aed-b3ab-a9112e2f53d9" to "Caffeine",
        "8a3a089c-1480-4812-b4af-c2183235257d" to "Nap",
        "302a41ce-24ac-46c8-80bd-68cfaa1d7b91" to "Meditation",
    )
}

internal fun activeEventTypeKey(displayName: String): String =
    displayName.trim().lowercase(Locale.ROOT).also {
        require(it.isNotEmpty()) { "Event type names must contain a visible character." }
    }
