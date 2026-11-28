package com.travelmate.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.travelmate.app.logic.Sanctuaries
import com.travelmate.app.data.WishlistStore
import com.travelmate.app.logic.Sanctuary
import com.travelmate.app.logic.SanctuaryMood
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

// The gold and obsidian look of the XPLORE website. These match ui.theme.Brand; they are kept here so this file stands alone.
private val Obsidian = Color(0xFF08080A)
private val Gold = Color(0xFFD8B768)
private val GoldBright = Color(0xFFFAECC8)
private val Ivory = Color(0xFFF4F2EC)
private val CardColor = Color(0xFF121217)
private val InkOnGold = Color(0xFF1A1405)
private val Display = com.travelmate.app.ui.theme.Brand.Display
private val GoldGradient = Brush.horizontalGradient(listOf(Gold, GoldBright))
private val FallbackGradient = Brush.linearGradient(listOf(Color(0xFF3A2E12), Color(0xFF1B1608), Color(0xFF0B0B0D)))

// ------------------------------------------------------------------------------------------------------ data and photos

/** Loads the bundled list once per run, off the main thread. */
private object SanctuaryData {
    @Volatile private var cached: List<Sanctuary>? = null
    suspend fun get(ctx: Context): List<Sanctuary> {
        cached?.let { return it }
        val list = withContext(Dispatchers.IO) {
            runCatching { ctx.applicationContext.assets.open(Sanctuaries.ASSET).bufferedReader().use { it.readText() } }.map { Sanctuaries.parse(it) }.getOrDefault(emptyList())
        }
        if (list.isNotEmpty()) cached = list
        return list
    }
}

/** The seven XPLORE travel moods, loaded once per run. */
private object SanctuaryMoodData {
    @Volatile private var cached: List<SanctuaryMood>? = null
    suspend fun get(ctx: Context): List<SanctuaryMood> {
        cached?.let { return it }
        val list = withContext(Dispatchers.IO) {
            runCatching { ctx.applicationContext.assets.open(Sanctuaries.MOODS_ASSET).bufferedReader().use { it.readText() } }.map { Sanctuaries.parseMoods(it) }.getOrDefault(emptyList())
        }
        if (list.isNotEmpty()) cached = list
        return list
    }
}

/**
 * Remembers the last opened place while the app is running, so when the app opens Sanctuaries again
 * (for example after "Plan this with XPLORE") it returns to that place. Cleared by the in-screen back.
 */
object SanctuaryState {
    @Volatile var lastId: String? = null
}

/** The hearts, kept in the private [WishlistStore] and shown as Compose state. */
private class WishState(private val store: WishlistStore) {
    var ids by mutableStateOf(store.list())
        private set
    fun has(id: String) = id in ids
    fun toggle(id: String) { store.toggle(id); ids = store.list() }
}

@Composable
private fun rememberWish(): WishState {
    val ctx = LocalContext.current
    return remember { WishState(WishlistStore.get(ctx)) }
}

@Composable
private fun HeartButton(on: Boolean, name: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.size(40.dp).clip(CircleShape).background(Color(0x88000000)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (on) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (on) "Remove $name from my wishlist" else "Add $name to my wishlist", tint = if (on) Gold else Ivory, modifier = Modifier.size(22.dp))
    }
}

/** Small memory cache for the photos. Decoded smaller than the bundled file when the picture is shown small, never on the main thread. */
private object SanctuaryImages {
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 1024 / 10).coerceIn(4_096L, 24_576L).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }

    /** Three sizes only, so the same photo is reused instead of decoded again and again. */
    fun bucket(px: Int) = if (px <= 240) 240 else if (px <= 480) 480 else 720
    private fun key(id: String, bucket: Int) = "$id@$bucket"
    fun peek(id: String, px: Int): Bitmap? = cache.get(key(id, bucket(px)))

    suspend fun load(ctx: Context, id: String, px: Int): Bitmap? {
        val b = bucket(px)
        cache.get(key(id, b))?.let { return it }
        val bmp = withContext(Dispatchers.IO) {
            runCatching {
                val path = "xplore/img/$id.jpg"
                val am = ctx.applicationContext.assets
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                am.open(path).use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= b) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.RGB_565 }
                am.open(path).use { BitmapFactory.decodeStream(it, null, opts) }
            }.getOrNull()
        }
        if (bmp != null) cache.put(key(id, b), bmp)
        return bmp
    }
}

private fun currentMonth() = LocalDate.now().monthValue

/** The photo, or a gold-dark card with the XPLORE mark when the photo is missing. */
@Composable
private fun SanctuaryPhoto(s: Sanctuary, widthDp: Int, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val px = with(LocalDensity.current) { widthDp.dp.roundToPx() }
    val bmp by produceState<ImageBitmap?>(SanctuaryImages.peek(s.id, px)?.asImageBitmap(), s.id, px) {
        if (value == null) value = SanctuaryImages.load(ctx, s.id, px)?.asImageBitmap()
    }
    val photo = bmp
    if (photo != null) {
        Image(photo, s.name, modifier, contentScale = ContentScale.Crop)
    } else {
        val mark = remember { ctx.resources.getIdentifier("ic_xplore_mark", "drawable", ctx.packageName) }
        Box(modifier.background(FallbackGradient), contentAlignment = Alignment.Center) {
            if (mark != 0) Image(painterResource(mark), null, Modifier.size(40.dp).alpha(0.55f))
            else Text("X", color = Gold.copy(alpha = 0.6f), fontFamily = Display, fontSize = 34.sp)
        }
    }
}

// ------------------------------------------------------------------------------------------------------ small pieces

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.height(38.dp).clip(shape)
            .then(if (selected) Modifier.background(GoldGradient) else Modifier.background(CardColor).border(BorderStroke(1.dp, Gold.copy(alpha = 0.35f)), shape))
            .clickable(onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (selected) InkOnGold else Ivory, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, fontSize = 14.sp) }
}

@Composable
private fun GoldButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(50)).background(GoldGradient).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = InkOnGold, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
}

@Composable
private fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier.fillMaxWidth().height(48.dp).clip(shape).border(BorderStroke(1.dp, Gold.copy(alpha = 0.5f)), shape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = GoldBright, fontWeight = FontWeight.Medium, fontSize = 15.sp) }
}

/** Quiet brand line at the bottom of a page (same words as ui.theme.BrandFooter). */
@Composable
private fun SanctuaryFooter() {
    Text("Travel Buddy by XPLORE", color = Gold.copy(alpha = 0.6f), fontFamily = Display, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}

private val ShadeBottom = Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000), Color(0xEE000000)))

// ------------------------------------------------------------------------------------------------------ Sanctuaries

/**
 * Sanctuaries: XPLORE's curated places. Browse, search, filter, open one for the full story.
 * [onEnquire] gets the place name when the quiet "Plan this with XPLORE" button is pressed.
 * [onOpenPlanner] gets the Trip planner country code (only offered when a bundled sample plan exists).
 * [isMember] is kept for the app to pass on; this screen looks and works the same for everyone.
 * [initialId] opens one place straight away (used by the seasonal guide).
 */
@Composable
fun SanctuariesScreen(
    onEnquire: (destinationName: String) -> Unit,
    onEnquireMany: (names: List<String>) -> Unit = { names -> onEnquire(names.joinToString(", ")) },
    onOpenPlanner: (iso: String) -> Unit,
    isMember: Boolean = false,
    initialId: String? = null,
) {
    val ctx = LocalContext.current
    val all by produceState(emptyList<Sanctuary>()) { value = SanctuaryData.get(ctx) }
    val moods by produceState(emptyList<SanctuaryMood>()) { value = SanctuaryMoodData.get(ctx) }
    val wish = rememberWish()
    // The last opened place comes back when the app opens this screen again (for example after "Plan this with XPLORE").
    var selectedId by rememberSaveable { mutableStateOf(initialId ?: SanctuaryState.lastId) }
    LaunchedEffect(initialId) { if (initialId != null) selectedId = initialId }
    LaunchedEffect(selectedId) { SanctuaryState.lastId = selectedId }
    val selected = selectedId?.let { id -> all.firstOrNull { it.id == id } }
    fun back() { selectedId = null; SanctuaryState.lastId = null }
    BackHandler(enabled = selected != null) { back() }

    Box(Modifier.fillMaxSize().background(Obsidian)) {
        if (selected != null) SanctuaryDetail(selected, wish, onBack = { back() }, onEnquire = onEnquire, onOpenPlanner = onOpenPlanner)
        else SanctuaryList(all, moods, wish, onOpen = { selectedId = it.id }, onEnquireMany = onEnquireMany)
    }
}

@Composable
private fun SanctuaryList(all: List<Sanctuary>, moods: List<SanctuaryMood>, wish: WishState, onOpen: (Sanctuary) -> Unit, onEnquireMany: (List<String>) -> Unit) {
    val ctx = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var filterName by rememberSaveable { mutableStateOf(Sanctuaries.Filter.ALL.name) }
    var area by rememberSaveable { mutableStateOf("") }
    var moodId by rememberSaveable { mutableStateOf("") }
    var onlyWish by rememberSaveable { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    val month = remember { currentMonth() }
    val filter = Sanctuaries.Filter.valueOf(filterName)
    // hearts for places that still exist, in the order they were added
    val hearted = remember(all, wish.ids) { val known = all.map { it.id }.toSet(); wish.ids.filter { it in known } }
    val shown = remember(all, query, filterName, area, moodId, onlyWish, hearted) {
        Sanctuaries.browse(all, filter, month, area, moodId, query, if (onlyWish) hearted else null)
    }
    val mood = moods.firstOrNull { it.id == moodId }
    val names = remember(all, hearted) { hearted.mapNotNull { id -> Sanctuaries.byId(all, id)?.name } }
    Box(Modifier.fillMaxSize()) {
    // imePadding on the list only, so the list stays visible above the keyboard
    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = if (hearted.isNotEmpty() && !searching) 88.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                com.travelmate.app.ui.theme.ScreenHeader("Sanctuaries", "Places XPLORE loves, to browse and dream about.")
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth().onFocusChanged { searching = it.isFocused },
                    placeholder = { Text("Search a place or country", color = Ivory.copy(alpha = 0.5f)) },
                    leadingIcon = { Icon(Icons.Filled.Search, null, tint = Gold) },
                    shape = RoundedCornerShape(50),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Ivory, unfocusedTextColor = Ivory, cursorColor = GoldBright,
                        focusedBorderColor = Gold, unfocusedBorderColor = Gold.copy(alpha = 0.35f),
                        focusedContainerColor = CardColor, unfocusedContainerColor = CardColor,
                    ),
                )
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(if (hearted.isEmpty()) "My wishlist" else "My wishlist (${hearted.size})", selected = onlyWish) { onlyWish = !onlyWish }
                    Sanctuaries.Filter.values().forEach { f ->
                        val label = if (f == Sanctuaries.Filter.THIS_MONTH) "Best this month" else f.label
                        Chip(label, selected = area.isEmpty() && filter == f) { filterName = f.name; area = "" }
                    }
                    Sanctuaries.CONTINENTS.forEach { c -> Chip(c, selected = area == c) { area = c; filterName = Sanctuaries.Filter.ALL.name } }
                }
                if (moods.isNotEmpty()) {
                    Text("How do you wish to feel?", color = Gold, fontFamily = Display, fontSize = 15.sp)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("Any mood", selected = moodId.isEmpty()) { moodId = "" }
                        moods.forEach { m -> Chip(m.label, selected = moodId == m.id) { moodId = if (moodId == m.id) "" else m.id } }
                    }
                    if (mood != null && mood.description.isNotBlank()) Text(mood.description, color = Ivory.copy(alpha = 0.75f), fontSize = 14.sp)
                }
                Text(
                    if (shown.isEmpty()) "" else if (filter == Sanctuaries.Filter.THIS_MONTH && area.isEmpty()) "${shown.size} places at their best in ${Sanctuaries.monthName(month)}" else if (shown.size == 1) "1 place" else "${shown.size} places",
                    color = Ivory.copy(alpha = 0.6f), fontSize = 13.sp,
                )
            }
        }
        if (shown.isEmpty()) {
            item {
                Text(
                    if (all.isEmpty()) "Loading the places..."
                    else if (onlyWish && hearted.isEmpty()) "Your wishlist is empty. Tap the heart on any place to save it here, then send the list to XPLORE."
                    else if (onlyWish) "None of your hearted places match these filters. Try clearing the mood or the area."
                    else "No place matches that. Try a shorter word, or clear the filter.",
                    color = Ivory.copy(alpha = 0.7f), modifier = Modifier.padding(vertical = 24.dp),
                )
            }
        }
        items(shown, key = { it.id }) { s -> SanctuaryCard(s, hearted = wish.has(s.id), onHeart = { wish.toggle(s.id) }, onClick = { onOpen(s) }) }
        if (hearted.isNotEmpty()) {
            item {
                QuietButton("Share my wishlist", onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, Sanctuaries.wishlistShareText(names)) }
                    ctx.startActivity(Intent.createChooser(send, "Share my wishlist").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                })
            }
        }
        item { Spacer(Modifier.height(8.dp)); SanctuaryFooter() }
    }
    if (hearted.isNotEmpty() && !searching) {
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Obsidian))).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp)) {
            GoldButton("Send my wishlist to XPLORE (${names.size})", onClick = { onEnquireMany(names) })
        }
    }
    }
}

@Composable
private fun SanctuaryCard(s: Sanctuary, hearted: Boolean, onHeart: () -> Unit, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Box(Modifier.fillMaxWidth().height(200.dp).clip(shape).border(BorderStroke(1.dp, Gold.copy(alpha = 0.25f)), shape).clickable(onClick = onClick)) {
        SanctuaryPhoto(s, widthDp = 360, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(ShadeBottom))
        HeartButton(hearted, s.name, onHeart, Modifier.align(Alignment.TopEnd).padding(10.dp))
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(s.name, color = Ivory, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 24.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(s.tagline, color = Ivory.copy(alpha = 0.85f), fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(s.country, color = GoldBright, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                if (s.months.isNotEmpty()) Text("Best: ${Sanctuaries.bestLabel(s)}", color = Ivory.copy(alpha = 0.75f), fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun SanctuaryDetail(s: Sanctuary, wish: WishState, onBack: () -> Unit, onEnquire: (String) -> Unit, onOpenPlanner: (String) -> Unit) {
    val ctx = LocalContext.current
    val month = remember { currentMonth() }
    val iso = Sanctuaries.plannerIso(s)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth().height(280.dp)) {
            SanctuaryPhoto(s, widthDp = 720, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(ShadeBottom))
            IconButton(onClick = onBack, modifier = Modifier.padding(8.dp).clip(CircleShape).background(Color(0x88000000))) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Ivory)
            }
            HeartButton(wish.has(s.id), s.name, { wish.toggle(s.id) }, Modifier.align(Alignment.TopEnd).padding(12.dp))
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(s.name, color = Ivory, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 36.sp)
                Text(listOf(s.city, s.country).filter { it.isNotBlank() && it != s.name }.joinToString(", ").ifEmpty { s.country }, color = GoldBright, fontSize = 14.sp)
            }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (s.tagline.isNotBlank()) Text(s.tagline, color = Ivory, fontFamily = Display, fontSize = 19.sp, lineHeight = 26.sp)
            val allMoods by produceState(emptyList<SanctuaryMood>()) { value = SanctuaryMoodData.get(ctx) }
            val moodLabels = s.moods.mapNotNull { id -> allMoods.firstOrNull { it.id == id }?.label }
            if (moodLabels.isNotEmpty()) Text(moodLabels.joinToString("  |  "), color = Gold, fontSize = 13.sp)
            Text(s.longDescription.ifBlank { s.description }, color = Ivory.copy(alpha = 0.85f), fontSize = 15.sp, lineHeight = 22.sp)

            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(CardColor).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Best time to go", color = Gold, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                listOf(1..6, 7..12).forEach { r ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (m in r) MonthBox(m, good = m in s.months, now = m == month, modifier = Modifier.weight(1f))
                    }
                }
                if (s.bestSeason.isNotBlank()) Text(s.bestSeason, color = Ivory.copy(alpha = 0.7f), fontSize = 13.sp)
                Text("Gold months are the best ones. The ring marks this month.", color = Ivory.copy(alpha = 0.45f), fontSize = 12.sp)
            }

            GoldButton("Plan this with XPLORE", onClick = { onEnquire(s.name) })
            if (iso != null) QuietButton("See a sample itinerary", onClick = { onOpenPlanner(iso) })
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).clickable {
                    val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, Sanctuaries.shareText(s)) }
                    ctx.startActivity(Intent.createChooser(send, "Share ${s.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Share, null, tint = Gold, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text("Share", color = GoldBright, fontSize = 15.sp)
            }
            SanctuaryFooter()
        }
    }
}

@Composable
private fun MonthBox(m: Int, good: Boolean, now: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.height(40.dp).clip(shape)
            .then(if (good) Modifier.background(GoldGradient) else Modifier.background(Color(0xFF1F1F25)))
            .then(if (now) Modifier.border(BorderStroke(2.dp, Ivory), shape) else Modifier),
        contentAlignment = Alignment.Center,
    ) { Text(Sanctuaries.shortMonth(m), color = if (good) InkOnGold else Ivory.copy(alpha = 0.55f), fontSize = 13.sp, fontWeight = if (good) FontWeight.Bold else FontWeight.Normal) }
}

// ------------------------------------------------------------------------------------------------------ seasonal guide

/** Where to go in each month. Tapping a place calls [onOpenSanctuary] with its id. */
@Composable
fun BestPlacesByMonthScreen(onOpenSanctuary: (id: String) -> Unit) {
    val ctx = LocalContext.current
    val all by produceState(emptyList<Sanctuary>()) { value = SanctuaryData.get(ctx) }
    val now = remember { currentMonth() }
    var month by rememberSaveable { mutableStateOf(now) }
    val wish = rememberWish()
    val here = remember(all, month) { Sanctuaries.bestIn(all, month) }
    val india = here.filter { it.isIndia }
    val abroad = here.filter { !it.isIndia }
    val chipsScroll = rememberScrollState()
    val chipStepPx = with(LocalDensity.current) { 100.dp.toPx() }
    LaunchedEffect(Unit) { chipsScroll.scrollTo(((now - 2).coerceAtLeast(0) * chipStepPx).toInt()) }

    Box(Modifier.fillMaxSize().background(Obsidian)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    com.travelmate.app.ui.theme.ScreenHeader("Where to go", "Pick a month to see the best places.")
                    Row(Modifier.fillMaxWidth().horizontalScroll(chipsScroll), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (m in 1..12) Chip(Sanctuaries.monthName(m), selected = m == month) { month = m }
                    }
                    Text("Where to go in ${Sanctuaries.monthName(month)}", color = Ivory, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                    Text(Sanctuaries.monthNote(month), color = Ivory.copy(alpha = 0.7f), fontSize = 14.sp)
                    Text(if (here.isEmpty()) "No places listed for this month." else if (here.size == 1) "1 place is at its best." else "${here.size} places are at their best.", color = Gold, fontSize = 13.sp)
                }
            }
            if (india.isNotEmpty()) {
                item(key = "h-india") { Text("India", color = Gold, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.padding(top = 6.dp)) }
                items(india, key = { "i-" + it.id }) { s -> SmallPlaceCard(s, wish.has(s.id), { wish.toggle(s.id) }) { onOpenSanctuary(s.id) } }
            }
            if (abroad.isNotEmpty()) {
                item(key = "h-intl") { Text("International", color = Gold, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.padding(top = 6.dp)) }
                items(abroad, key = { "w-" + it.id }) { s -> SmallPlaceCard(s, wish.has(s.id), { wish.toggle(s.id) }) { onOpenSanctuary(s.id) } }
            }
            item { Spacer(Modifier.height(8.dp)); SanctuaryFooter() }
        }
    }
}

@Composable
private fun SmallPlaceCard(s: Sanctuary, hearted: Boolean, onHeart: () -> Unit, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(CardColor).border(BorderStroke(1.dp, Gold.copy(alpha = 0.2f)), shape).clickable(onClick = onClick).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        SanctuaryPhoto(s, widthDp = 88, modifier = Modifier.size(width = 88.dp, height = 68.dp).clip(RoundedCornerShape(12.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(s.name, color = Ivory, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(s.country, color = GoldBright, fontSize = 12.sp, maxLines = 1)
            Text("Best: ${Sanctuaries.bestLabel(s)}", color = Ivory.copy(alpha = 0.65f), fontSize = 12.sp, maxLines = 1)
        }
        HeartButton(hearted, s.name, onHeart)
    }
}
