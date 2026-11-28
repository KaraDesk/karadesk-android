package com.karadesk

import com.karadesk.internal.model.AppCard
import com.karadesk.internal.model.CanvasAction
import com.karadesk.internal.model.CanvasComponent
import com.karadesk.internal.model.CanvasSaveState
import com.karadesk.internal.model.CanvasValue
import com.karadesk.internal.model.HomeCard
import com.karadesk.internal.model.KaraDeskJson
import com.karadesk.internal.model.MessageComponent
import com.karadesk.internal.ui.initialCanvasValues
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntegrationTest {
    private fun json(text: String) = KaraDeskJson.parseToJsonElement(text) as JsonObject

    @Test
    fun integrationHomeCardCarriesItsCanvas() {
        val card = HomeCard.from(
            json(
                """
                {"id": "s1", "type": "integration", "install_id": 7, "title": "",
                 "integration": {"install_id": 7, "integration_key": "statuspage", "name": "Statuspage"},
                 "card_id": "card_1",
                 "content": {"components": [{"type": "list", "items": [{"type": "item", "id": "status",
                   "title": "Status: All Systems Operational", "subtitle": "Updated Nov 27",
                   "image": "https://static.example.com/ok.png", "image_width": 32, "image_height": 32,
                   "action": {"type": "sheet", "url": "https://static.example.com/sheets/statuspage"}}]}]}}
                """,
            ),
        ) as HomeCard.Integration
        val list = card.card.content!!.first() as CanvasComponent.ListBlock

        assertEquals("Statuspage", card.title)
        assertEquals("card_1", card.card.cardId)
        assertEquals("Status: All Systems Operational", list.items.first().title)
        assertEquals(32, list.items.first().imageWidth)
        assertEquals(CanvasAction.Sheet("https://static.example.com/sheets/statuspage"), list.items.first().action)
        assertNull(HomeCard.from(json("""{"id": "s2", "type": "integration", "title": "Broken"}""")))
    }

    @Test
    fun everyComponentDecodesAndUnsafeOnesAreSkipped() {
        val card = AppCard.from(
            json(
                """
                {"name": "Dev", "card_id": "card_9", "content": {"components": [
                  {"type": "text", "text": "**Hello**", "style": "header", "align": "center", "bottom_margin": "none"},
                  {"type": "image", "url": "https://cdn.example.com/a.png", "width": 120, "height": 60, "rounded": true,
                   "action": {"type": "url", "url": "https://example.com"}},
                  {"type": "data-table", "items": [{"type": "field-value", "field": "Plan", "value": "Team"}]},
                  {"type": "list", "items": [{"type": "item", "id": "a", "title": "A", "action": {"type": "submit"}}]},
                  {"type": "divider"},
                  {"type": "spacer", "size": "l"},
                  {"type": "button", "id": "go", "label": "Go", "style": "secondary", "action": {"type": "submit"}},
                  {"type": "input", "id": "email", "value": "a@b.co", "save_state": "saved", "action": {"type": "submit"}},
                  {"type": "textarea", "id": "notes", "error": true},
                  {"type": "dropdown", "id": "plan", "options": [{"type": "option", "id": "p1", "text": "One"},
                    {"type": "option", "id": "p2", "text": "Two"}], "value": "p2"},
                  {"type": "single-select", "id": "size", "options": [{"type": "option", "id": "s", "text": "S"}],
                   "action": {"type": "submit"}},
                  {"type": "checkbox", "id": "topics", "option": [{"type": "option", "id": "t1", "text": "One"}], "value": ["t1"]},
                  {"type": "marquee", "text": "nope"},
                  {"type": "button", "id": "bad", "label": "Bad", "action": {"type": "url", "url": "javascript:alert(1)"}},
                  {"type": "image", "url": "http://insecure.example.com/a.png", "width": 10, "height": 10}
                ]}}
                """,
            ),
        )
        val components = card.content!!

        assertEquals(12, components.size)
        val text = components[0] as CanvasComponent.Text
        assertEquals("header", text.style)
        assertTrue(text.compact)
        assertEquals("https://example.com", (components[1] as CanvasComponent.Image).link)
        assertEquals(CanvasSaveState.SAVED, (components[7] as CanvasComponent.Input).saveState)
        assertEquals(CanvasAction.Submit, (components[10] as CanvasComponent.Choice).action)
        assertEquals(listOf("t1"), (components[11] as CanvasComponent.Choice).value)

        val values = initialCanvasValues(components)
        assertEquals(CanvasValue.Text("p2"), values["plan"])
        assertEquals(CanvasValue.Items(listOf("t1")), values["topics"])
        assertEquals(CanvasValue.Text("a@b.co"), values["email"])
    }

    @Test
    fun appComponentsInMessages() {
        val app = MessageComponent.from(
            json("""{"id": "app", "type": "app", "card_id": "card_5", "install_id": 3, "name": "Statuspage"}"""),
        ) as MessageComponent.App

        assertEquals("card_5", app.cardId)
        assertEquals("Statuspage", app.name)
    }

    @Test
    fun componentsCanHideTheComposer() {
        val hidden = MessageComponent.from(
            json("""{"id": "c1", "type": "buttons", "prompt": "Pick one", "composer": "hidden", "buttons": [{"id": "b1", "label": "Billing"}]}"""),
        )
        val shown = MessageComponent.from(
            json("""{"id": "c1", "type": "buttons", "prompt": "Pick one", "buttons": [{"id": "b1", "label": "Billing"}]}"""),
        )

        assertTrue(hidden!!.hidesComposer)
        assertFalse(shown!!.hidesComposer)
    }
}
