package com.kairotask.app.core.model

/**
 * 100% offline Natural Language Quick-Add tokenizer.
 *
 * Example:
 * "Ask Dad about car insurance @Call:Dad or @Parents !high ~10m #low *private"
 * -> title = "Ask Dad about car insurance"
 * -> triggerRule = AnyOf(PhoneCall("Dad"), LocationArrive("Parents"))
 * -> priority = HIGH
 * -> estimatedMinutes = 10
 * -> energyLevel = LOW
 * -> isPrivate = true
 */
data class ParsedTaskDraft(
    val title: String,
    val priority: TaskPriority = TaskPriority.MEDIUM,
    val estimatedMinutes: Int = 15,
    val energyLevel: EnergyLevel = EnergyLevel.MEDIUM,
    val isPrivate: Boolean = false,
    val isWorkRelated: Boolean = false,
    val triggerRule: TriggerRule? = null,
    val actionLink: TaskActionLink? = null,
    val recognizedTokens: List<String> = emptyList()
)

object QuickAddParser {

    private val durationRegex = Regex("^~(\\d+)(m|min|h|hr)$", RegexOption.IGNORE_CASE)

    fun parse(
        input: String,
        knownPlaces: List<SmartPlace> = emptyList(),
        knownNfcTags: List<NfcTagAnchor> = emptyList()
    ): ParsedTaskDraft {
        val rawTokens = input.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (rawTokens.isEmpty()) return ParsedTaskDraft(title = "")

        val titleParts = mutableListOf<String>()
        val recognized = mutableListOf<String>()
        val conditions = mutableListOf<TriggerCondition>()
        var combinatorIsOr = false

        var priority = TaskPriority.MEDIUM
        var estimatedMinutes = 15
        var energyLevel = EnergyLevel.MEDIUM
        var isPrivate = false
        var isWorkRelated = false
        var actionLink: TaskActionLink? = null

        var i = 0
        while (i < rawTokens.size) {
            val token = rawTokens[i]
            val lower = token.lowercase()

            when {
                // Connector between two @trigger tokens ("@Call:Dad or @Parents")
                (lower == "or" || lower == "and") &&
                    conditions.isNotEmpty() &&
                    i + 1 < rawTokens.size &&
                    rawTokens[i + 1].startsWith("@") -> {
                    if (lower == "or") combinatorIsOr = true
                    recognized += token.uppercase()
                }

                token.startsWith("@") && token.length > 1 -> {
                    val expr = token.substring(1)
                    val parsedCondition = parseContextToken(expr, knownPlaces, knownNfcTags)
                    conditions += parsedCondition.first
                    if (actionLink == null && parsedCondition.second != null) {
                        actionLink = parsedCondition.second
                    }
                    recognized += token
                }

                token.startsWith("!") && token.length > 1 -> {
                    when (lower.substring(1)) {
                        "low", "l" -> {
                            priority = TaskPriority.LOW
                            recognized += token
                        }
                        "med", "medium", "m" -> {
                            priority = TaskPriority.MEDIUM
                            recognized += token
                        }
                        "high", "h" -> {
                            priority = TaskPriority.HIGH
                            recognized += token
                        }
                        "urgent", "u", "critical" -> {
                            priority = TaskPriority.URGENT
                            recognized += token
                        }
                        else -> titleParts += token
                    }
                }

                durationRegex.matches(token) -> {
                    val match = durationRegex.matchEntire(token)!!
                    val value = match.groupValues[1].toIntOrNull() ?: 15
                    val unit = match.groupValues[2].lowercase()
                    estimatedMinutes = if (unit.startsWith("h")) value * 60 else value
                    recognized += token
                }

                token.startsWith("#") && token.length > 1 -> {
                    when (lower.substring(1)) {
                        "low", "easy", "idle" -> {
                            energyLevel = EnergyLevel.LOW
                            recognized += token
                        }
                        "med", "medium", "normal" -> {
                            energyLevel = EnergyLevel.MEDIUM
                            recognized += token
                        }
                        "deep", "focus", "high" -> {
                            energyLevel = EnergyLevel.DEEP_FOCUS
                            recognized += token
                        }
                        else -> titleParts += token
                    }
                }

                lower == "*private" || lower == "*vault" -> {
                    isPrivate = true
                    recognized += token
                }

                lower == "*work" || lower == "*office" -> {
                    isWorkRelated = true
                    recognized += token
                }

                else -> titleParts += token
            }
            i++
        }

        val rootNode: RuleNode? = when (conditions.size) {
            0 -> null
            1 -> RuleNode.Leaf(conditions.first())
            else -> if (combinatorIsOr) {
                RuleNode.AnyOf(conditions.map { RuleNode.Leaf(it) })
            } else {
                RuleNode.AllOf(conditions.map { RuleNode.Leaf(it) })
            }
        }

        val cleanedTitle = titleParts.joinToString(" ").trim()
        return ParsedTaskDraft(
            title = cleanedTitle.ifBlank { input.trim() },
            priority = priority,
            estimatedMinutes = estimatedMinutes,
            energyLevel = energyLevel,
            isPrivate = isPrivate,
            isWorkRelated = isWorkRelated,
            triggerRule = rootNode?.let { TriggerRule(rootNode = it) },
            actionLink = actionLink,
            recognizedTokens = recognized
        )
    }

    private fun parseContextToken(
        expr: String,
        knownPlaces: List<SmartPlace>,
        knownNfcTags: List<NfcTagAnchor>
    ): Pair<TriggerCondition, TaskActionLink?> {
        val lower = expr.lowercase()
        return when {
            lower.startsWith("call:") -> {
                val contact = expr.substringAfter(":").replace('_', ' ')
                TriggerCondition.PhoneCall(
                    direction = CallDirection.ANY,
                    contactNameOrNumber = contact
                ) to TaskActionLink(
                    type = ActionLinkType.DIAL_CONTACT,
                    label = "Call $contact",
                    targetValue = contact
                )
            }

            lower.startsWith("msg:") -> {
                val kw = expr.substringAfter(":").split(",").map { it.trim() }.filter { it.isNotEmpty() }
                TriggerCondition.MessagingKeyword(keywords = kw) to null
            }

            lower == "car" || lower == "entercar" -> {
                TriggerCondition.CarEnter() to null
            }

            lower == "exitcar" || lower == "park" -> {
                TriggerCondition.CarExit() to null
            }

            lower.startsWith("leave:") -> {
                val placeKey = expr.substringAfter(":")
                val matched = matchPlace(placeKey, knownPlaces)
                TriggerCondition.LocationLeave(
                    placeId = matched?.id ?: placeKey.lowercase(),
                    placeNameHint = matched?.name ?: placeKey
                ) to null
            }

            lower.startsWith("nfc:") -> {
                val tagKey = expr.substringAfter(":")
                val matched = knownNfcTags.firstOrNull {
                    it.label.equals(tagKey, ignoreCase = true) || it.tagUid.equals(tagKey, ignoreCase = true)
                }
                TriggerCondition.NfcTap(
                    tagUid = matched?.tagUid ?: tagKey.lowercase(),
                    tagLabelHint = matched?.label ?: tagKey
                ) to null
            }

            else -> {
                val matched = matchPlace(expr, knownPlaces)
                val navLink = matched?.let {
                    TaskActionLink(
                        type = ActionLinkType.NAVIGATE_TO_PLACE,
                        label = "Navigate to ${it.name}",
                        targetValue = "${it.latitude},${it.longitude}"
                    )
                }
                TriggerCondition.LocationArrive(
                    placeId = matched?.id ?: expr.lowercase(),
                    placeNameHint = matched?.name ?: expr
                ) to navLink
            }
        }
    }

    private fun matchPlace(query: String, knownPlaces: List<SmartPlace>): SmartPlace? {
        return knownPlaces.firstOrNull { place ->
            place.name.equals(query, ignoreCase = true) ||
                place.category.displayName.equals(query, ignoreCase = true) ||
                place.category.name.equals(query, ignoreCase = true) ||
                place.name.replace(" ", "").equals(query, ignoreCase = true)
        }
    }
}
