package com.wojtek.jagiellonskie.domain.usecase

import com.wojtek.jagiellonskie.domain.model.RecipeLinkInfo
import com.wojtek.jagiellonskie.domain.model.RecipeLinkKind

object RecipeUrlParser {
    private val youtubeHosts = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "youtu.be",
        "www.youtu.be",
    )

    fun parse(rawUrl: String?): RecipeLinkInfo? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return null

        val normalized = when {
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("http://", ignoreCase = true) -> trimmed
            trimmed.contains("://") -> return null // reject unsupported schemes (e.g. javascript:)
            else -> "https://$trimmed"
        }

        val afterScheme = normalized.substringAfter("://")
        val authority = afterScheme
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringBefore(':')
            .lowercase()

        if (authority.isEmpty() || !authority.contains('.') || authority.contains(' ')) {
            return null
        }

        val kind = if (authority in youtubeHosts || authority.endsWith(".youtube.com")) {
            RecipeLinkKind.YOUTUBE
        } else {
            RecipeLinkKind.WEB
        }

        val displayHost = authority.removePrefix("www.")
        return RecipeLinkInfo(
            normalizedUrl = normalized,
            displayHost = displayHost,
            kind = kind,
        )
    }

    fun isValidOrBlank(rawUrl: String?): Boolean {
        val trimmed = rawUrl?.trim().orEmpty()
        return trimmed.isEmpty() || parse(trimmed) != null
    }
}
