package com.kairotask.app.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class QuickAddParserTest {

    private val places = listOf(
        SmartPlace(id = "p_parents", name = "Parents", category = PlaceCategory.PARENTS, latitude = 37.75, longitude = -122.44),
        SmartPlace(id = "p_market", name = "FreshMart", category = PlaceCategory.SUPERMARKET, latitude = 37.78, longitude = -122.41)
    )

    @Test
    fun `parses prompt example with OR context, priority, duration, energy, and private flag`() {
        val draft = QuickAddParser.parse(
            input = "Ask Dad about car insurance @Call:Dad or @Parents !high ~10m #low *private",
            knownPlaces = places
        )

        assertThat(draft.title).isEqualTo("Ask Dad about car insurance")
        assertThat(draft.priority).isEqualTo(TaskPriority.HIGH)
        assertThat(draft.estimatedMinutes).isEqualTo(10)
        assertThat(draft.energyLevel).isEqualTo(EnergyLevel.LOW)
        assertThat(draft.isPrivate).isTrue()
        assertThat(draft.actionLink?.type).isEqualTo(ActionLinkType.DIAL_CONTACT)

        val root = draft.triggerRule?.rootNode
        assertThat(root).isInstanceOf(RuleNode.AnyOf::class.java)
        val children = (root as RuleNode.AnyOf).children
        assertThat(children).hasSize(2)
        val callCond = (children[0] as RuleNode.Leaf).condition as TriggerCondition.PhoneCall
        val placeCond = (children[1] as RuleNode.Leaf).condition as TriggerCondition.LocationArrive
        assertThat(callCond.contactNameOrNumber).isEqualTo("Dad")
        assertThat(placeCond.placeId).isEqualTo("p_parents")
    }

    @Test
    fun `parses AND context, hours duration, work tag, and messaging keywords`() {
        val draft = QuickAddParser.parse(
            input = "Review vendor invoice @Msg:invoice,delivery and @FreshMart !urgent ~2h #deep *work",
            knownPlaces = places
        )

        assertThat(draft.title).isEqualTo("Review vendor invoice")
        assertThat(draft.priority).isEqualTo(TaskPriority.URGENT)
        assertThat(draft.estimatedMinutes).isEqualTo(120)
        assertThat(draft.energyLevel).isEqualTo(EnergyLevel.DEEP_FOCUS)
        assertThat(draft.isWorkRelated).isTrue()
        assertThat(draft.triggerRule?.rootNode).isInstanceOf(RuleNode.AllOf::class.java)
    }
}
