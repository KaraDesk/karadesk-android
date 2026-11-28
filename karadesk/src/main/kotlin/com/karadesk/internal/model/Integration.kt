package com.karadesk.internal.model

import kotlinx.serialization.json.JsonObject

internal enum class CanvasTone {
    NEUTRAL,
    SUCCESS,
    WARNING,
    DANGER,
    INFO,
    ;

    companion object {
        fun from(value: String?): CanvasTone = when (value) {
            "success" -> SUCCESS
            "warning" -> WARNING
            "danger" -> DANGER
            "info" -> INFO
            else -> NEUTRAL
        }
    }
}

internal data class CanvasBadge(val label: String, val tone: CanvasTone) {
    companion object {
        fun from(json: JsonObject?): CanvasBadge? {
            json ?: return null

            return CanvasBadge(json.str("label") ?: return null, CanvasTone.from(json.str("tone")))
        }
    }
}

internal sealed interface CanvasComponent {
    data class Heading(val text: String, val subtitle: String?, val url: String?, val badge: CanvasBadge?) : CanvasComponent

    data class Text(val text: String, val muted: Boolean) : CanvasComponent

    data class Rows(val rows: List<Row>) : CanvasComponent

    data class ListBlock(val title: String?, val empty: String?, val items: List<Item>) : CanvasComponent

    data class Notice(val text: String, val tone: CanvasTone) : CanvasComponent

    data object Divider : CanvasComponent

    data class Link(val label: String, val url: String) : CanvasComponent

    data class Row(val label: String, val value: String, val url: String?, val tone: CanvasTone)

    data class Item(
        val title: String,
        val subtitle: String?,
        val meta: String?,
        val badge: CanvasBadge?,
        val url: String?,
    )

    companion object {
        fun from(json: JsonObject): CanvasComponent? {
            return when (json.str("type")) {
            "heading" -> Heading(
                text = json.str("text") ?: return null,
                subtitle = json.str("subtitle"),
                url = json.url("url"),
                badge = CanvasBadge.from(json.obj("badge")),
            )
            "text" -> Text(json.str("text") ?: return null, json.str("style") == "muted")
            "rows" -> Rows(
                json.list("rows") { row ->
                    row.str("label")?.let { Row(it, row.str("value", ""), row.url("url"), CanvasTone.from(row.str("tone"))) }
                },
            )
            "list" -> ListBlock(
                title = json.str("title"),
                empty = json.str("empty"),
                items = json.list("items") { item ->
                    item.str("title")?.let {
                        Item(it, item.str("subtitle"), item.str("meta"), CanvasBadge.from(item.obj("badge")), item.url("url"))
                    }
                },
            )
            "notice" -> Notice(json.str("text") ?: return null, CanvasTone.from(json.str("tone")))
            "divider" -> Divider
            "button" -> json.obj("action")
                ?.takeIf { it.str("type") == "open_url" }
                ?.url("url")
                ?.let { url -> Link(json.str("label") ?: return null, url) }
            else -> null
            }
        }
    }
}

internal data class IntegrationScreen(
    val installId: Long,
    val name: String,
    val components: List<CanvasComponent>?,
    val error: String?,
) {
    companion object {
        fun from(json: JsonObject): IntegrationScreen? {
            return IntegrationScreen(
                installId = json.long("install_id") ?: return null,
                name = json.str("name", ""),
                components = json.obj("canvas")?.list("components", CanvasComponent::from),
                error = json.str("error"),
            )
        }
    }
}
