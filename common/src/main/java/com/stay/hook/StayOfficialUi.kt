package com.stay.hook

import android.graphics.Bitmap
import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.stay.core.ModuleResources
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.IosDynamicTypeSize
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.scaffold.GlasmioPinnedListPage
import io.github.neoruaa.glasmio.ui.GlasmioCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar

@Composable
internal fun StayOfficialApp(
    cards: List<StayOfficialCard>,
    onBack: () -> Unit,
    onOpenArticle: (StayOfficialCard, StayOfficialArticle) -> Unit,
    onOpenProfile: (StayOfficialCard) -> Unit,
) {
    val hostContext = LocalContext.current
    val moduleContext = ModuleResources.wrap(hostContext)
    CompositionLocalProvider(LocalContext provides moduleContext) {
        GlasmioTheme(dynamicTypeSize = IosDynamicTypeSize.Small) {
            val background = GlasmioTheme.colors.groupedBackground
            GlasmioBackdropHost(
                sampledColor = background,
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(
                    modifier = Modifier.fillMaxSize().background(background),
                ) {
                    GlasmioPinnedListPage(
                        title = "公众号",
                        onNavigateBack = onBack,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (cards.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(top = 120.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "暂无公众号消息",
                                        color = GlasmioTheme.colors.secondaryContent,
                                        fontSize = 14.sp,
                                    )
                                }
                            }
                        } else {
                            items(cards, key = { it.username }) { card ->
                                StayOfficialCardItem(
                                    card = card,
                                    onOpenArticle = onOpenArticle,
                                    onOpenProfile = onOpenProfile,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StayOfficialCardItem(
    card: StayOfficialCard,
    onOpenArticle: (StayOfficialCard, StayOfficialArticle) -> Unit,
    onOpenProfile: (StayOfficialCard) -> Unit,
) {
    val main = card.articles.firstOrNull() ?: return
    val colors = GlasmioTheme.colors
    GlasmioCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = { onOpenArticle(card, main) },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(
                    start = 14.dp,
                    top = 12.dp,
                    end = 14.dp,
                    bottom = 8.dp,
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StayOfficialAvatar(
                    username = card.username,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable { onOpenProfile(card) },
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = card.name,
                    modifier = Modifier.weight(1f).clickable { onOpenProfile(card) },
                    color = colors.content,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = formatStayOfficialTime(card.timeMs),
                    color = colors.secondaryContent,
                    fontSize = 12.sp,
                    maxLines = 1,
                )
            }
            Text(
                text = main.title.ifBlank { main.digest.take(80) }.ifBlank { "查看公众号文章" },
                modifier = Modifier.fillMaxWidth().padding(
                    start = 16.dp,
                    top = 2.dp,
                    end = 16.dp,
                    bottom = 12.dp,
                ),
                color = colors.content,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 22.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (main.coverUrl.isNotBlank()) {
                StayOfficialRemoteImage(
                    url = main.coverUrl,
                    modifier = Modifier.fillMaxWidth().aspectRatio(2.35f),
                )
            }
            card.articles.drop(1).forEach { article ->
                StayOfficialSubRow(
                    article = article,
                    onClick = { onOpenArticle(card, article) },
                )
            }
        }
    }
}

@Composable
private fun StayOfficialSubRow(
    article: StayOfficialArticle,
    onClick: () -> Unit,
) {
    val colors = GlasmioTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = article.title.ifBlank { article.digest.take(80) },
            modifier = Modifier.weight(1f),
            color = colors.content,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (article.coverUrl.isNotBlank()) {
            Spacer(Modifier.width(10.dp))
            StayOfficialRemoteImage(
                url = article.coverUrl,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
            )
        }
    }
}

@Composable
private fun StayOfficialRemoteImage(
    url: String,
    modifier: Modifier,
) {
    val bitmap by produceState<Bitmap?>(
        initialValue = StayOfficialImageLoader.cached(url),
        key1 = url,
    ) {
        if (value == null) {
            value = withContext(Dispatchers.IO) { StayOfficialImageLoader.load(url) }
        }
    }
    val placeholder = GlasmioTheme.colors.secondaryContent.copy(alpha = 0.12f)
    Box(modifier = modifier.background(placeholder)) {
        val image = bitmap
        if (image != null && !image.isRecycled) {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun StayOfficialAvatar(
    username: String,
    modifier: Modifier,
) {
    val placeholder = GlasmioTheme.colors.secondaryContent.copy(alpha = 0.14f).toArgb()
    AndroidView(
        modifier = modifier,
        factory = { context ->
            ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(placeholder)
            }
        },
        update = { view ->
            view.setBackgroundColor(placeholder)
            if (view.tag != username) {
                view.tag = username
                StayOfficialData.loadAvatar(view, username)
            }
        },
    )
}

internal fun formatStayOfficialTime(timeMs: Long): String {
    if (timeMs <= 0L) return ""
    val now = System.currentTimeMillis()
    val diff = (now - timeMs).coerceAtLeast(0L)
    val minute = 60_000L
    val hour = 60 * minute
    val day = 24 * hour
    return when {
        diff < minute -> "刚刚"
        diff < hour -> "${diff / minute}分钟前"
        diff < day -> "${diff / hour}小时前"
        else -> {
            val nowCal = Calendar.getInstance()
            val thenCal = Calendar.getInstance().apply { timeInMillis = timeMs }
            val yesterday = nowCal.get(Calendar.YEAR) == thenCal.get(Calendar.YEAR) &&
                nowCal.get(Calendar.DAY_OF_YEAR) - thenCal.get(Calendar.DAY_OF_YEAR) == 1
            when {
                yesterday -> "昨天"
                nowCal.get(Calendar.YEAR) == thenCal.get(Calendar.YEAR) ->
                    "%02d-%02d".format(thenCal.get(Calendar.MONTH) + 1, thenCal.get(Calendar.DAY_OF_MONTH))
                else -> "%04d-%02d-%02d".format(
                    thenCal.get(Calendar.YEAR),
                    thenCal.get(Calendar.MONTH) + 1,
                    thenCal.get(Calendar.DAY_OF_MONTH),
                )
            }
        }
    }
}
