package com.karadesk.internal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.karadesk.KaraDeskException
import com.karadesk.R
import com.karadesk.internal.model.CanvasBadge
import com.karadesk.internal.model.CanvasComponent
import com.karadesk.internal.model.CanvasTone
import com.karadesk.internal.store.MessengerStore
import kotlinx.coroutines.delay
import com.karadesk.internal.model.IntegrationScreen as IntegrationData

private const val REFRESH_MS = 60_000L

internal fun CanvasTone.color(fallback: Color): Color = when (this) {
    CanvasTone.NEUTRAL -> fallback
    CanvasTone.SUCCESS -> Color(0xFF22A55B)
    CanvasTone.WARNING -> Color(0xFFE0860B)
    CanvasTone.DANGER -> Color(0xFFE5484D)
    CanvasTone.INFO -> Color(0xFF2F80ED)
}

@Composable
internal fun IntegrationScreen(store: MessengerStore, router: Router, route: Route.Integration, onClose: () -> Unit) {
    val palette = KaraDeskTheme.palette
    var screen by remember { mutableStateOf<IntegrationData?>(null) }
    var loadError by remember { mutableStateOf<KaraDeskException?>(null) }
    var loaded by remember { mutableStateOf(false) }

    DefaultStatusBarIcons()

    suspend fun load() {
        try {
            screen = store.integration(route.installId)
            loadError = null
        } catch (error: KaraDeskException) {
            loadError = error
        }

        loaded = true
    }

    LaunchedEffect(route) {
        while (true) {
            load()
            delay(REFRESH_MS)
        }
    }

    Column(Modifier.fillMaxSize().background(palette.surface)) {
        MessengerTopBar(
            title = { Text(route.title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            router = router,
            onClose = onClose,
        )

        Box(Modifier.weight(1f)) {
            val components = screen?.components

            when {
                components != null -> Column(
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
                ) {
                    components.forEach { CanvasBlock(it) }
                }
                loadError?.isRetryable == true && screen == null -> ErrorState(
                    loadError!!,
                    title = stringResource(R.string.karadesk_integration_load_failed),
                ) { load() }
                loaded -> Text(
                    screen?.error ?: stringResource(R.string.karadesk_integration_unavailable),
                    color = palette.secondaryText,
                    modifier = Modifier.fillMaxWidth().padding(top = 80.dp, start = 20.dp, end = 20.dp),
                )
                else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = KaraDeskTheme.brand.tint, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                }
            }
        }
    }
}

@Composable
private fun CanvasBlock(component: CanvasComponent) {
    val palette = KaraDeskTheme.palette
    val context = LocalContext.current

    when (component) {
        is CanvasComponent.Heading -> Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                Modifier
                    .weight(1f)
                    .then(component.url?.let { url -> Modifier.clickableWithRole { openUrl(context, url) } } ?: Modifier),
            ) {
                Text(
                    component.text,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    color = palette.text,
                    modifier = Modifier.semantics { heading() },
                )
                component.subtitle?.takeIf { it.isNotEmpty() }?.let {
                    Text(it, fontSize = 14.sp, color = palette.secondaryText)
                }
            }
            component.badge?.let { CanvasBadgeLabel(it) }
        }
        is CanvasComponent.Text -> Text(
            component.text,
            fontSize = if (component.muted) 13.sp else 15.sp,
            color = if (component.muted) palette.secondaryText else palette.text,
        )
        is CanvasComponent.Rows -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            component.rows.forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    Text(row.label, fontSize = 14.sp, color = palette.secondaryText)
                    Spacer(Modifier.weight(1f).width(12.dp))
                    Text(row.value, fontSize = 14.sp, color = row.tone.color(palette.text))
                }
            }
        }
        is CanvasComponent.ListBlock -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            component.title?.takeIf { it.isNotEmpty() }?.let {
                Text(
                    it.uppercase(),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.secondaryText,
                    modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() },
                )
            }

            if (component.items.isEmpty()) {
                Text(component.empty.orEmpty(), fontSize = 14.sp, color = palette.secondaryText, modifier = Modifier.padding(horizontal = 4.dp))
            } else {
                Column(Modifier.card()) {
                    component.items.forEachIndexed { index, item ->
                        if (index > 0) {
                            HorizontalDivider(color = palette.separator, modifier = Modifier.padding(start = 16.dp))
                        }
                        CanvasItemRow(item)
                    }
                }
            }
        }
        is CanvasComponent.Notice -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(component.tone.color(palette.secondaryText).copy(alpha = 0.13f))
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(component.tone.color(palette.secondaryText)))
            Text(component.text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = palette.text)
        }
        CanvasComponent.Divider -> HorizontalDivider(color = palette.separator)
        is CanvasComponent.Link -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .card()
                .clickableWithRole { openUrl(context, component.url) }
                .padding(vertical = 13.dp),
        ) {
            Text(component.label, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = palette.text)
            Icon(KaraDeskIcons.ArrowOutward, null, tint = palette.text, modifier = Modifier.padding(start = 6.dp).size(16.dp))
        }
    }
}

@Composable
private fun CanvasItemRow(item: CanvasComponent.Item) {
    val palette = KaraDeskTheme.palette
    val context = LocalContext.current

    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .then(item.url?.let { url -> Modifier.clickableWithRole { openUrl(context, url) } } ?: Modifier)
            .padding(horizontal = 16.dp, vertical = 13.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(item.title, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = palette.text)
            item.subtitle?.takeIf { it.isNotEmpty() }?.let { Text(it, fontSize = 13.sp, color = palette.secondaryText) }
            item.meta?.takeIf { it.isNotEmpty() }?.let { Text(it, fontSize = 12.sp, color = palette.secondaryText) }
        }
        item.badge?.let { CanvasBadgeLabel(it) }
    }
}

@Composable
private fun CanvasBadgeLabel(badge: CanvasBadge) {
    val palette = KaraDeskTheme.palette
    val color = badge.tone.color(palette.secondaryText)

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(badge.label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = color, maxLines = 1)
    }
}
