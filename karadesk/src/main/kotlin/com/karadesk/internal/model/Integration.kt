package com.karadesk.internal.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

private fun JsonObject.httpUrl(key: String, secureOnly: Boolean): String? {
    val value = url(key) ?: return null
    val lower = value.lowercase()

    return when {
        lower.startsWith("https://") -> value
        !secureOnly && lower.startsWith("http://") -> value
        else -> null
    }
}

internal sealed interface CanvasAction {
    data object Submit : CanvasAction

    data class Url(val url: String) : CanvasAction

    data class Sheet(val url: String) : CanvasAction

    companion object {
        fun from(json: JsonObject?): CanvasAction? {
            json ?: return null

            return when (json.str("type")) {
                "submit" -> Submit
                "url" -> json.httpUrl("url", secureOnly = false)?.let(::Url)
                "sheet" -> json.httpUrl("url", secureOnly = true)?.let(::Sheet)
                else -> null
            }
        }
    }
}

internal data class CanvasOption(val id: String, val text: String, val disabled: Boolean) {
    companion object {
        fun from(json: JsonObject): CanvasOption? {
            return CanvasOption(
                id = json.str("id") ?: return null,
                text = json.str("text") ?: return null,
                disabled = json.bool("disabled", false),
            )
        }
    }
}

internal enum class CanvasSaveState {
    UNSAVED,
    SAVED,
    FAILED,
    ;

    companion object {
        fun from(value: String?) = when (value) {
            "saved" -> SAVED
            "failed" -> FAILED
            else -> UNSAVED
        }
    }
}

internal data class CanvasListItem(
    val id: String,
    val title: String,
    val subtitle: String?,
    val tertiaryText: String?,
    val image: String?,
    val imageWidth: Int?,
    val imageHeight: Int?,
    val roundedImage: Boolean,
    val disabled: Boolean,
    val action: CanvasAction?,
) {
    companion object {
        fun from(json: JsonObject): CanvasListItem? {
            return CanvasListItem(
                id = json.str("id") ?: return null,
                title = json.str("title") ?: return null,
                subtitle = json.str("subtitle"),
                tertiaryText = json.str("tertiary_text"),
                image = json.httpUrl("image", secureOnly = true),
                imageWidth = json.int("image_width"),
                imageHeight = json.int("image_height"),
                roundedImage = json.bool("rounded_image", false),
                disabled = json.bool("disabled", false),
                action = CanvasAction.from(json.obj("action")),
            )
        }
    }
}

internal enum class CanvasAlign { LEFT, CENTER, RIGHT, FULL_WIDTH }

private fun alignOf(value: String?) = when (value) {
    "center" -> CanvasAlign.CENTER
    "right" -> CanvasAlign.RIGHT
    "full_width" -> CanvasAlign.FULL_WIDTH
    else -> CanvasAlign.LEFT
}

internal sealed interface CanvasComponent {
    data class Text(val text: String, val align: CanvasAlign, val style: String, val compact: Boolean) : CanvasComponent

    data class Image(
        val url: String,
        val width: Int,
        val height: Int,
        val align: CanvasAlign,
        val rounded: Boolean,
        val compact: Boolean,
        val link: String?,
    ) : CanvasComponent

    data class DataTable(val items: List<Pair<String, String>>) : CanvasComponent

    data class ListBlock(val items: List<CanvasListItem>, val disabled: Boolean) : CanvasComponent

    data class Divider(val compact: Boolean) : CanvasComponent

    data class Spacer(val size: String) : CanvasComponent

    data class Button(
        val id: String,
        val label: String,
        val action: CanvasAction,
        val style: String,
        val disabled: Boolean,
    ) : CanvasComponent

    data class Input(
        val id: String,
        val label: String?,
        val placeholder: String?,
        val value: String,
        val action: CanvasAction?,
        val saveState: CanvasSaveState,
        val disabled: Boolean,
    ) : CanvasComponent

    data class TextArea(
        val id: String,
        val label: String?,
        val placeholder: String?,
        val value: String,
        val error: Boolean,
        val disabled: Boolean,
    ) : CanvasComponent

    data class Choice(
        val kind: String,
        val id: String,
        val label: String?,
        val options: List<CanvasOption>,
        val value: List<String>,
        val action: CanvasAction?,
        val saveState: CanvasSaveState,
        val disabled: Boolean,
    ) : CanvasComponent

    companion object {
        fun from(json: JsonObject): CanvasComponent? {
            val compact = json.str("bottom_margin") == "none"

            return when (val type = json.str("type")) {
                "text" -> Text(
                    text = json.str("text") ?: return null,
                    align = alignOf(json.str("align")),
                    style = json.str("style") ?: "paragraph",
                    compact = compact,
                )
                "image" -> Image(
                    url = json.httpUrl("url", secureOnly = true) ?: return null,
                    width = json.int("width") ?: 64,
                    height = json.int("height") ?: 64,
                    align = alignOf(json.str("align")),
                    rounded = json.bool("rounded", false),
                    compact = compact,
                    link = (CanvasAction.from(json.obj("action")) as? CanvasAction.Url)?.url,
                )
                "data-table" -> DataTable(
                    json.list("items") { item -> item.str("field")?.let { it to item.str("value", "") } },
                )
                "list" -> ListBlock(json.list("items", CanvasListItem::from), json.bool("disabled", false))
                "divider" -> Divider(compact)
                "spacer" -> Spacer(json.str("size") ?: "s")
                "button" -> Button(
                    id = json.str("id") ?: return null,
                    label = json.str("label") ?: return null,
                    action = CanvasAction.from(json.obj("action")) ?: return null,
                    style = json.str("style") ?: "primary",
                    disabled = json.bool("disabled", false),
                )
                "input" -> Input(
                    id = json.str("id") ?: return null,
                    label = json.str("label"),
                    placeholder = json.str("placeholder"),
                    value = json.str("value", ""),
                    action = CanvasAction.from(json.obj("action")),
                    saveState = CanvasSaveState.from(json.str("save_state")),
                    disabled = json.bool("disabled", false),
                )
                "textarea" -> TextArea(
                    id = json.str("id") ?: return null,
                    label = json.str("label"),
                    placeholder = json.str("placeholder"),
                    value = json.str("value", ""),
                    error = json.bool("error", false),
                    disabled = json.bool("disabled", false),
                )
                "dropdown", "single-select", "checkbox" -> {
                    val options = json.list("options", CanvasOption::from).ifEmpty { json.list("option", CanvasOption::from) }

                    if (options.isEmpty()) {
                        return null
                    }

                    val value = if (type == "checkbox") {
                        (json["value"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                    } else {
                        listOfNotNull(json.str("value")?.takeIf { it.isNotEmpty() })
                    }

                    Choice(
                        kind = type,
                        id = json.str("id") ?: return null,
                        label = json.str("label"),
                        options = options,
                        value = value,
                        action = if (type == "single-select") CanvasAction.from(json.obj("action")) else null,
                        saveState = CanvasSaveState.from(json.str("save_state")),
                        disabled = json.bool("disabled", false),
                    )
                }
                else -> null
            }
        }
    }
}

internal data class AppCard(
    val name: String,
    val cardId: String?,
    val content: List<CanvasComponent>?,
    val completed: Boolean,
    val error: String?,
) {
    companion object {
        fun from(json: JsonObject): AppCard = AppCard(
            name = json.str("name", ""),
            cardId = json.str("card_id"),
            content = json.obj("content")?.list("components", CanvasComponent::from),
            completed = json.bool("completed", false),
            error = json.str("error"),
        )
    }
}

internal sealed interface CardTarget {
    val key: String

    data class Card(val id: String) : CardTarget {
        override val key = "card:$id"
    }

    data class Home(val id: String) : CardTarget {
        override val key = "home:$id"
    }
}

internal data class OpenedSheet(val url: String, val payload: String, val signature: String?) {
    companion object {
        fun from(json: JsonObject): OpenedSheet? {
            return OpenedSheet(
                url = json.httpUrl("url", secureOnly = true) ?: return null,
                payload = json.str("payload") ?: return null,
                signature = json.str("signature"),
            )
        }
    }
}

internal sealed interface CanvasValue {
    data class Text(val value: String) : CanvasValue

    data class Items(val values: List<String>) : CanvasValue

    fun toJson(): JsonElement = when (this) {
        is Text -> JsonPrimitive(value)
        is Items -> JsonArray(values.map(::JsonPrimitive))
    }
}
