package com.karadesk.internal.ui

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.karadesk.KaraDeskException
import com.karadesk.R
import com.karadesk.internal.model.AppCard
import com.karadesk.internal.model.CanvasAction
import com.karadesk.internal.model.CanvasAlign
import com.karadesk.internal.model.CanvasComponent
import com.karadesk.internal.model.CanvasListItem
import com.karadesk.internal.model.CanvasSaveState
import com.karadesk.internal.model.CanvasValue
import com.karadesk.internal.model.CardTarget
import com.karadesk.internal.model.KaraDeskJson
import com.karadesk.internal.store.MessengerStore
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import java.net.URLEncoder

internal fun initialCanvasValues(components: List<CanvasComponent>): Map<String, CanvasValue> = buildMap {
    components.forEach { component ->
        when (component) {
            is CanvasComponent.Input -> put(component.id, CanvasValue.Text(component.value))
            is CanvasComponent.TextArea -> put(component.id, CanvasValue.Text(component.value))
            is CanvasComponent.Choice -> when (component.kind) {
                "checkbox" -> put(component.id, CanvasValue.Items(component.value))
                "dropdown" -> put(
                    component.id,
                    CanvasValue.Text(component.value.firstOrNull() ?: component.options.firstOrNull { !it.disabled }?.id.orEmpty()),
                )
                else -> put(component.id, CanvasValue.Text(component.value.firstOrNull().orEmpty()))
            }
            else -> Unit
        }
    }
}

@Composable
internal fun AppCardView(store: MessengerStore, router: Router, target: CardTarget, initial: AppCard? = null) {
    val cards by store.cards.collectAsStateWithLifecycle()
    val card = cards[target.key] ?: initial
    val palette = KaraDeskTheme.palette
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    val unavailable = stringResource(R.string.karadesk_integration_unavailable)

    LaunchedEffect(target) {
        initial?.let { store.seedCard(target, it) }

        if (store.card(target) == null) {
            try {
                store.loadCard(target)
            } catch (error: KaraDeskException) {
                failure = unavailable
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val content = card?.content

        when {
            content != null -> androidx.compose.runtime.key(content) {
                CanvasView(
                    components = content,
                    pending = pending,
                    onSubmit = { id, values ->
                        scope.launch {
                            pending = true
                            failure = null

                            try {
                                store.submitCard(target, id, values)
                            } catch (error: KaraDeskException) {
                                failure = error.message
                            } finally {
                                pending = false
                            }
                        }
                    },
                    onSheet = { id, values ->
                        scope.launch {
                            try {
                                store.openSheet(target, id, values)?.let { router.push(Route.Sheet(target, it)) }
                            } catch (error: KaraDeskException) {
                                failure = error.message
                            }
                        }
                    },
                )
            }
            card != null -> Text(card.error ?: unavailable, color = palette.secondaryText, fontSize = 14.sp)
            failure == null -> Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = KaraDeskTheme.brand.tint, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
            }
        }

        failure?.let { Text(it, color = Color(0xFFE5484D), fontSize = 13.sp) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CanvasView(
    components: List<CanvasComponent>,
    pending: Boolean,
    onSubmit: (String, Map<String, CanvasValue>) -> Unit,
    onSheet: ((String, Map<String, CanvasValue>) -> Unit)? = null,
) {
    val values = remember { mutableStateMapOf<String, CanvasValue>().apply { putAll(initialCanvasValues(components)) } }
    val context = LocalContext.current
    val palette = KaraDeskTheme.palette
    val brand = KaraDeskTheme.brand

    fun run(id: String, action: CanvasAction, next: Map<String, CanvasValue> = values.toMap()) {
        if (pending) {
            return
        }

        when (action) {
            is CanvasAction.Url -> openUrl(context, action.url)
            is CanvasAction.Sheet -> onSheet?.invoke(id, next) ?: openUrl(context, action.url)
            CanvasAction.Submit -> onSubmit(id, next)
        }
    }

    fun text(id: String) = (values[id] as? CanvasValue.Text)?.value.orEmpty()

    @Composable
    fun Labeled(label: String?, content: @Composable () -> Unit) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 10.dp)) {
            label?.takeIf { it.isNotEmpty() }?.let {
                Text(it, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = palette.secondaryText)
            }
            content()
        }
    }

    Column(Modifier.fillMaxWidth()) {
        components.forEach { component ->
            when (component) {
                is CanvasComponent.Text -> {
                    val align = when (component.align) {
                        CanvasAlign.CENTER -> TextAlign.Center
                        CanvasAlign.RIGHT -> TextAlign.End
                        else -> TextAlign.Start
                    }
                    val color = when (component.style) {
                        "muted" -> palette.secondaryText
                        "error" -> Color(0xFFE5484D)
                        else -> palette.text
                    }

                    Text(
                        Markdown.parse(component.text, brand.tint),
                        color = color,
                        textAlign = align,
                        fontSize = when (component.style) {
                            "header" -> 17.sp
                            "muted" -> 13.sp
                            else -> 15.sp
                        },
                        fontWeight = if (component.style == "header") FontWeight.SemiBold else null,
                        modifier = Modifier.fillMaxWidth().padding(bottom = if (component.compact) 0.dp else 10.dp),
                    )
                }
                is CanvasComponent.Image -> Box(
                    Modifier.fillMaxWidth().padding(bottom = if (component.compact) 0.dp else 10.dp),
                    contentAlignment = when (component.align) {
                        CanvasAlign.CENTER -> Alignment.Center
                        CanvasAlign.RIGHT -> Alignment.CenterEnd
                        else -> Alignment.CenterStart
                    },
                ) {
                    val shape = RoundedCornerShape(if (component.rounded) 12.dp else 0.dp)
                    val base = if (component.align == CanvasAlign.FULL_WIDTH) {
                        Modifier.fillMaxWidth()
                    } else {
                        Modifier.widthIn(max = component.width.dp)
                    }

                    RemoteImage(
                        component.url,
                        null,
                        base
                            .clip(shape)
                            .then(component.link?.let { link -> Modifier.clickableWithRole { openUrl(context, link) } } ?: Modifier),
                        contentScale = ContentScale.FillWidth,
                    )
                }
                is CanvasComponent.DataTable -> Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(bottom = 10.dp),
                ) {
                    component.items.forEach { (field, value) ->
                        Row(Modifier.fillMaxWidth()) {
                            Text(field, color = palette.secondaryText, fontSize = 14.sp)
                            Spacer(Modifier.weight(1f))
                            Text(value, color = palette.text, fontSize = 14.sp, textAlign = TextAlign.End)
                        }
                    }
                }
                is CanvasComponent.ListBlock -> Column(Modifier.padding(bottom = 10.dp)) {
                    component.items.forEachIndexed { index, item ->
                        if (index > 0) {
                            HorizontalDivider(color = palette.separator)
                        }
                        CanvasListRow(item, component.disabled || pending) { action -> run(item.id, action) }
                    }
                }
                is CanvasComponent.Divider -> HorizontalDivider(
                    color = palette.separator,
                    modifier = Modifier.padding(bottom = if (component.compact) 0.dp else 10.dp),
                )
                is CanvasComponent.Spacer -> Spacer(
                    Modifier.height(
                        when (component.size) {
                            "xs" -> 4.dp
                            "m" -> 16.dp
                            "l" -> 24.dp
                            "xl" -> 40.dp
                            else -> 8.dp
                        },
                    ),
                )
                is CanvasComponent.Button -> {
                    val enabled = !component.disabled && !pending
                    val label: @Composable () -> Unit = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(component.label, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                            if (component.action !is CanvasAction.Submit) {
                                Icon(KaraDeskIcons.ArrowOutward, null, modifier = Modifier.size(14.dp))
                            }
                        }
                    }

                    when (component.style) {
                        "link" -> Box(
                            Modifier
                                .padding(bottom = 8.dp)
                                .clickableWithRole { if (enabled) run(component.id, component.action) },
                        ) {
                            androidx.compose.runtime.CompositionLocalProvider(
                                androidx.compose.material3.LocalContentColor provides palette.secondaryText,
                            ) { label() }
                        }
                        else -> {
                            val primary = component.style == "primary"

                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .padding(bottom = 8.dp)
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (primary) brand.accent else Color.Transparent)
                                    .then(if (primary) Modifier else Modifier.border(1.dp, palette.cardBorder, RoundedCornerShape(12.dp)))
                                    .clickableWithRole { if (enabled) run(component.id, component.action) },
                            ) {
                                androidx.compose.runtime.CompositionLocalProvider(
                                    androidx.compose.material3.LocalContentColor provides
                                        (if (primary) brand.onAccent else palette.text).copy(alpha = if (enabled) 1f else 0.5f),
                                ) { label() }
                            }
                        }
                    }
                }
                is CanvasComponent.Input -> Labeled(component.label) {
                    val saved = component.saveState == CanvasSaveState.SAVED
                    val action = component.action

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = text(component.id),
                            onValueChange = { values[component.id] = CanvasValue.Text(it) },
                            placeholder = component.placeholder?.let { { Text(it) } },
                            singleLine = true,
                            isError = component.saveState == CanvasSaveState.FAILED,
                            enabled = !component.disabled && !saved && !pending,
                            keyboardOptions = KeyboardOptions(imeAction = if (action != null) ImeAction.Go else ImeAction.Done),
                            keyboardActions = KeyboardActions(onGo = { action?.let { run(component.id, it) } }),
                            modifier = Modifier.weight(1f),
                        )
                        if (action != null) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(brand.accent)
                                    .clickableWithRole(stringResource(R.string.karadesk_send)) {
                                        if (!saved) run(component.id, action)
                                    },
                            ) {
                                Icon(
                                    if (saved) KaraDeskIcons.Check else KaraDeskIcons.Send,
                                    null,
                                    tint = brand.onAccent,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                is CanvasComponent.TextArea -> Labeled(component.label) {
                    OutlinedTextField(
                        value = text(component.id),
                        onValueChange = { values[component.id] = CanvasValue.Text(it) },
                        placeholder = component.placeholder?.let { { Text(it) } },
                        minLines = 3,
                        maxLines = 8,
                        isError = component.error,
                        enabled = !component.disabled && !pending,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                is CanvasComponent.Choice -> Labeled(component.label) {
                    val disabled = component.disabled || component.saveState == CanvasSaveState.SAVED || pending

                    when (component.kind) {
                        "dropdown" -> {
                            var open by remember { mutableStateOf(false) }
                            val selected = component.options.firstOrNull { it.id == text(component.id) }

                            Box {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(1.dp, palette.cardBorder, RoundedCornerShape(10.dp))
                                        .clickableWithRole(role = Role.DropdownList) { if (!disabled) open = true }
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                ) {
                                    Text(selected?.text.orEmpty(), color = palette.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                                    Icon(KaraDeskIcons.ChevronRight, null, tint = palette.secondaryText, modifier = Modifier.size(18.dp))
                                }
                                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                                    component.options.forEach { option ->
                                        DropdownMenuItem(
                                            text = { Text(option.text) },
                                            enabled = !option.disabled,
                                            onClick = {
                                                values[component.id] = CanvasValue.Text(option.id)
                                                open = false
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        "single-select" -> FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            component.options.forEach { option ->
                                val selected = text(component.id) == option.id
                                val enabled = !disabled && !option.disabled

                                Box(
                                    Modifier
                                        .clip(CircleShape)
                                        .background(if (selected) brand.accent else palette.fill)
                                        .clickableWithRole(role = Role.RadioButton) {
                                            if (enabled) {
                                                values[component.id] = CanvasValue.Text(option.id)
                                                component.action?.let { action ->
                                                    run(component.id, action, values.toMap() + (component.id to CanvasValue.Text(option.id)))
                                                }
                                            }
                                        }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        option.text,
                                        fontSize = 14.sp,
                                        color = (if (selected) brand.onAccent else palette.text).copy(alpha = if (enabled) 1f else 0.5f),
                                    )
                                }
                            }
                        }
                        else -> Column {
                            component.options.forEach { option ->
                                val current = (values[component.id] as? CanvasValue.Items)?.values.orEmpty()
                                val checked = option.id in current

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = checked,
                                        enabled = !disabled && !option.disabled,
                                        onCheckedChange = { on ->
                                            values[component.id] = CanvasValue.Items(if (on) current + option.id else current - option.id)
                                        },
                                    )
                                    Text(option.text, color = palette.text, fontSize = 15.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CanvasListRow(item: CanvasListItem, listDisabled: Boolean, onAction: (CanvasAction) -> Unit) {
    val palette = KaraDeskTheme.palette
    val disabled = listDisabled || item.disabled
    val action = item.action

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (action != null && !disabled) Modifier.clickableWithRole { onAction(action) } else Modifier)
            .padding(vertical = 10.dp),
    ) {
        item.image?.let { image ->
            val width = (item.imageWidth ?: 32).dp
            val height = (item.imageHeight ?: 32).dp

            RemoteImage(
                image,
                null,
                Modifier
                    .size(width, height)
                    .clip(if (item.roundedImage) CircleShape else RoundedCornerShape(6.dp)),
                contentScale = ContentScale.Crop,
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = palette.text)
            item.subtitle?.takeIf { it.isNotEmpty() }?.let {
                Text(it, fontSize = 13.sp, color = palette.secondaryText)
            }
        }
        item.tertiaryText?.takeIf { it.isNotEmpty() }?.let {
            Text(it, fontSize = 12.sp, color = palette.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        when (action) {
            is CanvasAction.Url -> Icon(KaraDeskIcons.ArrowOutward, null, tint = palette.tertiaryText, modifier = Modifier.size(16.dp))
            null -> Unit
            else -> Icon(KaraDeskIcons.ChevronRight, null, tint = palette.tertiaryText, modifier = Modifier.size(18.dp))
        }
    }
}

private const val SHEET_BRIDGE = """
(function () {
  if (window.KaraDeskSheet && window.KaraDeskSheet.__native) { return; }
  window.KaraDeskSheet = {
    __native: true,
    submitSheet: function (values) { KaraDeskNative.submit(JSON.stringify(values || {})); },
    closeSheet: function () { KaraDeskNative.close(); },
    setTitle: function (title) { KaraDeskNative.title(String(title || "")); }
  };
})();
"""

@SuppressLint("SetJavaScriptEnabled")
private fun createSheetWebView(context: android.content.Context, bridge: SheetBridge, sheet: com.karadesk.internal.model.OpenedSheet): WebView {
    val webView = WebView(context)

    webView.settings.javaScriptEnabled = true
    webView.settings.domStorageEnabled = true
    webView.addJavascriptInterface(bridge, "KaraDeskNative")
    webView.webViewClient = object : WebViewClient() {
        override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
            view.evaluateJavascript(SHEET_BRIDGE, null)
        }

        override fun onPageFinished(view: WebView, url: String?) {
            view.evaluateJavascript(SHEET_BRIDGE, null)
        }
    }

    val body = listOf("payload" to sheet.payload, "signature" to sheet.signature.orEmpty())
        .joinToString("&") { (key, value) -> "$key=${URLEncoder.encode(value, "UTF-8")}" }

    webView.postUrl(sheet.url, body.toByteArray())

    return webView
}

private class SheetBridge(
    private val onSubmit: (String) -> Unit,
    private val onClose: () -> Unit,
    private val onTitle: (String) -> Unit,
) {
    @JavascriptInterface
    fun submit(json: String) = onSubmit(json)

    @JavascriptInterface
    fun close() = onClose()

    @JavascriptInterface
    fun title(text: String) = onTitle(text)
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun SheetScreen(store: MessengerStore, router: Router, route: Route.Sheet, onClose: () -> Unit) {
    val palette = KaraDeskTheme.palette
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var failure by remember { mutableStateOf<String?>(null) }
    val bridge: SheetBridge = remember {
        SheetBridge(
            onSubmit = { json ->
                val values = runCatching { KaraDeskJson.parseToJsonElement(json) as? JsonObject }.getOrNull() ?: JsonObject(emptyMap())

                scope.launch {
                    try {
                        store.submitSheet(route.target, values)
                        router.pop()
                    } catch (error: KaraDeskException) {
                        failure = error.message
                    }
                }
            },
            onClose = { scope.launch { router.pop() } },
            onTitle = { text -> scope.launch { title = text.take(80) } },
        )
    }

    DefaultStatusBarIcons()

    Column(Modifier.fillMaxSize().background(palette.surface)) {
        MessengerTopBar(
            title = { Text(title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            router = router,
            onClose = onClose,
        )

        Box(Modifier.weight(1f)) {
            var webView by remember { mutableStateOf<WebView?>(null) }

            AndroidView(
                factory = { context -> createSheetWebView(context, bridge, route.sheet).also { webView = it } },
                modifier = Modifier.fillMaxSize(),
            )

            DisposableEffect(Unit) {
                onDispose {
                    webView?.removeJavascriptInterface("KaraDeskNative")
                    webView?.destroy()
                }
            }

            failure?.let {
                Text(
                    it,
                    color = Color.White,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(16.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFE5484D))
                        .padding(10.dp),
                )
            }
        }
    }
}
