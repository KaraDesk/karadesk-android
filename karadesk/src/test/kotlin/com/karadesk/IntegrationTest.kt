package com.karadesk

import com.karadesk.internal.model.CanvasComponent
import com.karadesk.internal.model.CanvasTone
import com.karadesk.internal.model.HomeCard
import com.karadesk.internal.model.IntegrationScreen
import com.karadesk.internal.model.KaraDeskJson
import com.karadesk.internal.model.MessageComponent
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntegrationTest {
    private fun json(text: String) = KaraDeskJson.parseToJsonElement(text) as JsonObject

    @Test
    fun integrationCardsUseTheirTitleOrTheIntegrationName() {
        val named = HomeCard.from(
            json(
                """
                {"id": "s1", "type": "integration", "install_id": 7, "title": "",
                 "integration": {"install_id": 7, "integration_key": "statuspage", "name": "Statuspage", "icon_url": null},
                 "summary": {"title": "Partial System Outage", "subtitle": "Sign in is failing", "tone": "danger"}}
                """,
            ),
        ) as HomeCard.Integration
        val titled = HomeCard.from(
            json(
                """
                {"id": "s2", "type": "integration", "install_id": 8, "title": "System status",
                 "integration": {"name": "Statuspage"}, "summary": null}
                """,
            ),
        ) as HomeCard.Integration

        assertEquals(7L, named.installId)
        assertEquals("Statuspage", named.title)
        assertEquals(HomeCard.Integration.Summary("Partial System Outage", "Sign in is failing", CanvasTone.DANGER), named.summary)
        assertEquals("System status", titled.title)
        assertNull(titled.summary)
        assertNull(HomeCard.from(json("""{"id": "s3", "type": "integration", "title": "Broken"}""")))
    }

    @Test
    fun integrationScreenSkipsWhatItCannotRender() {
        val screen = IntegrationScreen.from(
            json(
                """
                {"install_id": 7, "integration_key": "statuspage", "name": "Statuspage", "error": null,
                 "canvas": {"components": [
                   {"type": "notice", "tone": "warning", "text": "Degraded Performance"},
                   {"type": "list", "title": "Components", "items": [
                     {"title": "API", "badge": {"label": "Degraded", "tone": "warning"}},
                     {"title": "Dashboard", "badge": {"label": "Operational", "tone": "sparkly"}}
                   ]},
                   {"type": "input", "id": "query"},
                   {"type": "button", "label": "Search", "action": {"type": "submit", "id": "search"}},
                   {"type": "rows", "rows": [{"label": "Region", "value": "US"}]},
                   {"type": "divider"},
                   {"type": "text", "text": "Updated just now", "style": "muted"},
                   {"type": "button", "label": "View full status page", "action": {"type": "open_url", "url": "https://status.example.com"}}
                 ]}}
                """,
            ),
        )
        assertNotNull(screen?.components)
        val components = screen!!.components!!

        assertEquals(6, components.size)
        assertEquals(CanvasComponent.Notice("Degraded Performance", CanvasTone.WARNING), components.first())
        val list = components[1] as CanvasComponent.ListBlock
        assertEquals(listOf(CanvasTone.WARNING, CanvasTone.NEUTRAL), list.items.map { it.badge?.tone })
        assertEquals(CanvasComponent.Text("Updated just now", muted = true), components[4])
        assertEquals(CanvasComponent.Link("View full status page", "https://status.example.com"), components.last())
    }

    @Test
    fun unavailableIntegrationScreen() {
        val screen = IntegrationScreen.from(
            json("""{"install_id": 7, "name": "Statuspage", "canvas": null, "error": "Statuspage isn't available right now."}"""),
        )

        assertNull(screen?.components)
        assertEquals("Statuspage isn't available right now.", screen?.error)
    }

    @Test
    fun componentsCanHideTheComposer() {
        val hidden = MessageComponent.from(
            json("""{"id": "c1", "type": "buttons", "prompt": "Pick one", "composer": "hidden", "buttons": [{"id": "b1", "label": "Billing"}]}"""),
        )
        val shown = MessageComponent.from(
            json("""{"id": "c1", "type": "buttons", "prompt": "Pick one", "buttons": [{"id": "b1", "label": "Billing"}]}"""),
        )
        val unknown = MessageComponent.from(json("""{"id": "c2", "type": "carousel", "composer": "hidden"}"""))

        assertTrue(hidden!!.hidesComposer)
        assertFalse(shown!!.hidesComposer)
        assertTrue(unknown!!.hidesComposer)
    }
}
