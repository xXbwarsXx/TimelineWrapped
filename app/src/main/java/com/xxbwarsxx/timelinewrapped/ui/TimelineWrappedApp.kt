package com.xxbwarsxx.timelinewrapped.ui
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.rounded.Map
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.input.pointer.pointerInput
import com.xxbwarsxx.timelinewrapped.data.JourneyMemory
import com.xxbwarsxx.timelinewrapped.data.TimelineProfile

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DirectionsBike
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.xxbwarsxx.timelinewrapped.data.TimelineDataset
import com.xxbwarsxx.timelinewrapped.data.TimelineParser
import com.xxbwarsxx.timelinewrapped.domain.PeriodType
import com.xxbwarsxx.timelinewrapped.domain.TimelineAnalytics
import com.xxbwarsxx.timelinewrapped.domain.TimelineSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.format.DateTimeFormatter
import java.util.Locale

private val AppBackground = Color(0xFF090A12)
private val CardBackground = Color(0xFF141625)
private val MutedText = Color(0xFFAAAFC5)
private val AccentPurple = Color(0xFFB8A7FF)
private val AccentMint = Color(0xFF85E4CF)

private enum class MainTab { SUMMARY, MAP }

@Composable
fun TimelineWrappedApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var dataset by remember { mutableStateOf<TimelineDataset?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var selectedPeriod by remember { mutableStateOf(PeriodType.YEAR) }
    var selectedTab by remember { mutableStateOf(MainTab.SUMMARY) }

    fun processImport(uri: Uri) {
        scope.launch {
            isLoading = true
            errorMessage = null
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val temporary = File(context.filesDir, "timeline_export.json.part")
                    val destination = File(context.filesDir, "timeline_export.json")
                    temporary.delete()
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(temporary).use { output -> input.copyTo(output) }
                    } ?: error("A fájl nem nyitható meg.")
                    val parsed = TimelineParser.parse(temporary)
                    require(parsed.records.isNotEmpty()) {
                        "Nem találtam feldolgozható utazási vagy helylátogatási adatot. Ellenőrizd, hogy a Google Timeline.json fájlt választottad-e ki."
                    }
                    if (destination.exists()) destination.delete()
                    check(temporary.renameTo(destination)) {
                        "Az importált fájlt nem sikerült elmenteni az alkalmazás tárhelyére."
                    }
                    parsed
                }
            }
            result.onSuccess {
                dataset = it
                selectedPeriod = PeriodType.YEAR
            }.onFailure {
                errorMessage = it.message ?: "Ismeretlen hiba történt az importálás során."
            }
            isLoading = false
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(::processImport)
    }

    LaunchedEffect(Unit) {
        val saved = File(context.filesDir, "timeline_export.json")
        if (saved.exists() && saved.length() > 0L) {
            isLoading = true
            runCatching { withContext(Dispatchers.IO) { TimelineParser.parse(saved) } }
                .onSuccess { dataset = it }
                .onFailure { errorMessage = it.message ?: "A korábban importált fájl nem olvasható." }
            isLoading = false
        }
    }

    fun launchImport() {
        filePicker.launch(arrayOf("application/json", "text/json", "application/octet-stream", "*/*"))
    }

    fun shareSummary(summary: TimelineSummary) {
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    ShareCardRenderer.render(context, summary)
                }
            }.onSuccess { uri ->
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "Timeline Wrapped")
                    clipData = android.content.ClipData.newUri(context.contentResolver, "Timeline Wrapped", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "Wrapped-kártya megosztása"))
            }.onFailure {
                errorMessage = "A megosztókép elkészítése nem sikerült: " + (it.message ?: "ismeretlen hiba")
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(AppBackground)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        if (isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = AccentPurple)
                    Spacer(Modifier.height(16.dp))
                    Text("Idővonal feldolgozása…", color = Color.White, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    Text("Nagyobb export esetén ez eltarthat egy ideig.", color = MutedText, fontSize = 12.sp)
                }
            }
        } else if (dataset == null) {
            WelcomeScreen(errorMessage, ::launchImport)
        } else {
            val summary = remember(dataset, selectedPeriod) { dataset?.let { TimelineAnalytics.summarize(it, selectedPeriod) } }
            if (summary == null) WelcomeScreen(errorMessage ?: "Nincs megjeleníthető időszak.", ::launchImport)
            else DashboardScreen(
                dataset!!, summary, selectedPeriod, { selectedPeriod = it },
                ::launchImport, { shareSummary(summary) }, errorMessage,
                selectedTab, { selectedTab = it }
            )
        }
    }
}

@Composable
private fun WelcomeScreen(errorMessage: String?, onImport: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier.size(104.dp).shadow(24.dp, CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFF715BDB), Color(0xFF37BFAF))), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(48.dp))
        }
        Spacer(Modifier.height(28.dp))
        Text("A te éved.\nA te történeted.", color = Color.White, fontSize = 34.sp, lineHeight = 39.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(
            "Fedezd fel, mennyit utaztál, merre jártál, és hogyan telt az időd – heti, havi és éves összesítésben.",
            color = MutedText, fontSize = 15.sp, lineHeight = 23.sp
        )
        Spacer(Modifier.height(30.dp))
        Surface(color = CardBackground, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.LocationOn, tint = AccentMint, contentDescription = null)
                    Spacer(Modifier.width(10.dp))
                    Text("Az adataid nálad maradnak", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Az idővonalat közvetlenül a telefonodon dolgozzuk fel. A helyelőzményeidet nem töltjük fel sehova.",
                    color = MutedText, fontSize = 13.sp, lineHeight = 19.sp
                )
            }
        }
        errorMessage?.let {
            Spacer(Modifier.height(16.dp))
            Text(it, color = Color(0xFFFFA0A8), fontSize = 13.sp)
        }
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onImport,
            modifier = Modifier.fillMaxWidth().height(58.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB7A5FF), contentColor = Color(0xFF21134C))
        ) {
            Icon(Icons.Rounded.FileUpload, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text("Timeline export importálása", fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Spacer(Modifier.height(14.dp))
        Text("Beállítások → Hely → Helyszolgáltatások → Idővonal → Export", color = MutedText, fontSize = 11.sp)
    }
}

@Composable
private fun DashboardScreen(
    dataset: TimelineDataset,
    summary: TimelineSummary,
    selectedPeriod: PeriodType,
    onPeriodSelected: (PeriodType) -> Unit,
    onImport: () -> Unit,
    onShare: () -> Unit,
    errorMessage: String?,
    selectedTab: MainTab,
    onTabSelected: (MainTab) -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        AnimatedContent(targetState = selectedTab, modifier = Modifier.fillMaxSize(), label = "main-tab") { tab ->
            when (tab) {
                MainTab.SUMMARY -> OverviewContent(dataset, summary, selectedPeriod, onPeriodSelected, onImport, onShare, errorMessage)
                MainTab.MAP -> MapScreen(dataset)
            }
        }
        BottomPillNavigation(
            selectedTab = selectedTab,
            onSelect = onTabSelected,
            modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 24.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun BottomPillNavigation(selectedTab: MainTab, onSelect: (MainTab) -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = Color(0xFF1B1E2D).copy(alpha = 0.97f),
        shape = RoundedCornerShape(30.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        shadowElevation = 18.dp
    ) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(5.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            NavigationPillItem(Modifier.weight(1f), selectedTab == MainTab.SUMMARY,
                Icons.Rounded.AutoAwesome, "Összegzés") { onSelect(MainTab.SUMMARY) }
            NavigationPillItem(Modifier.weight(1f), selectedTab == MainTab.MAP,
                Icons.Rounded.Map, "Térkép") { onSelect(MainTab.MAP) }
        }
    }
}

@Composable
private fun NavigationPillItem(
    modifier: Modifier,
    selected: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxSize(),
        color = if (selected) Color(0xFFB7A5FF) else Color.Transparent,
        contentColor = if (selected) Color(0xFF21134C) else MutedText,
        shape = RoundedCornerShape(25.dp)
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
        }
    }
}

@Composable
private fun OverviewContent(
    dataset: TimelineDataset,
    summary: TimelineSummary,
    selectedPeriod: PeriodType,
    onPeriodSelected: (PeriodType) -> Unit,
    onImport: () -> Unit,
    onShare: () -> Unit,
    errorMessage: String?
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 136.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("TIMELINE", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                Text("WRAPPED  ·  A TE UTAZÁSAID", color = AccentPurple, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.7.sp)
            }
            IconButton(onClick = onShare) { Icon(Icons.Rounded.Share, "Megosztás", tint = Color.White) }
            IconButton(onClick = onImport) { Icon(Icons.Rounded.FileUpload, "Új export", tint = AccentMint) }
        }
        HeroCard(summary)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PeriodType.entries.forEach { period ->
                val selected = selectedPeriod == period
                Surface(
                    onClick = { onPeriodSelected(period) },
                    color = if (selected) Color(0xFFB7A5FF) else CardBackground,
                    contentColor = if (selected) Color(0xFF21134C) else MutedText,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(Modifier.padding(vertical = 13.dp), contentAlignment = Alignment.Center) {
                        Text(period.label, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }
        ChartCard(summary)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCard(Modifier.weight(1f), Icons.Rounded.Route, "UTAZÁS", summary.tripCount.toString(), "mozgásszakasz")
            MetricCard(Modifier.weight(1f), Icons.Rounded.Place, "HELYEK", summary.placesCount.toString(), summary.visitCount.toString() + " látogatás")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCard(Modifier.weight(1f), Icons.Rounded.AccessTime, "ÚTON TÖLTÖTT IDŐ", formatDuration(summary.travelMinutes), summary.activeDays.toString() + " aktív nap")
            MetricCard(Modifier.weight(1f), Icons.Rounded.CalendarMonth, "LEGHOSSZABB ÚT", formatNumber(summary.longestTripKm) + " km", "egyetlen szakasz")
        }
        if (summary.modes.isNotEmpty()) ModesCard(summary)
        if (dataset.profile.frequentTrips.isNotEmpty() || dataset.profile.travelModeAffinities.isNotEmpty()) {
            ProfileInsightsCard(dataset.profile)
        }
        if (dataset.journeyMemories.isNotEmpty()) JourneyMemoriesCard(dataset.journeyMemories)
        if (summary.topPlaces.isNotEmpty()) PlacesCard(summary)
        errorMessage?.let { Text(it, color = Color(0xFFFFA0A8), fontSize = 12.sp) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.AutoAwesome, tint = AccentPurple, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(7.dp))
            Text(dataset.parsedSegments.toString() + " idővonalszegmens feldolgozva · az adatok csak ezen az eszközön vannak tárolva",
                color = MutedText, fontSize = 10.sp, lineHeight = 15.sp)
        }
    }
}

@Composable
private fun HeroCard(summary: TimelineSummary) {
    val animatedDistance by animateFloatAsState(summary.distanceKm.toFloat(), animationSpec = tween(850), label = "distance-counter")
    val dateFormatter = DateTimeFormatter.ofPattern("yyyy. MMM d.", Locale("hu", "HU"))
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF4A3DA3), Color(0xFF654FC1), Color(0xFF147B7D))))
            .padding(23.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when (summary.period) {
                        PeriodType.WEEK -> "EZEN A HÉTEN"
                        PeriodType.MONTH -> "EBBEN A HÓNAPBAN"
                        PeriodType.YEAR -> "EBBEN AZ ÉVBEN"
                    },
                    color = Color.White.copy(alpha = 0.78f), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp
                )
                Spacer(Modifier.weight(1f))
                Icon(Icons.Rounded.AutoAwesome, tint = Color.White.copy(alpha = 0.9f), contentDescription = null)
            }
            Spacer(Modifier.height(18.dp))
            AnimatedContent(targetState = animatedDistance, label = "distance-value") { value ->
                Text(formatNumber(value.toDouble()) + " km", color = Color.White, fontSize = 39.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.6).sp, maxLines = 1)
            }
            Text("megtett távolság", color = Color.White.copy(alpha = 0.82f), fontSize = 13.sp)
            Spacer(Modifier.height(23.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = Color.White.copy(alpha = 0.16f), shape = RoundedCornerShape(12.dp)) {
                    Text(
                        summary.rangeStart.format(dateFormatter) + " – " + summary.rangeEnd.format(dateFormatter),
                        color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(summary.tripCount.toString() + " út", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun ChartCard(summary: TimelineSummary) {
    val maxValue = (summary.chart.maxOfOrNull { it.value } ?: 0.0).coerceAtLeast(0.1)
    var selectedIndex by remember(summary) { mutableIntStateOf(-1) }
    val selectedPoint = summary.chart.getOrNull(selectedIndex)

    Surface(color = CardBackground, shape = RoundedCornerShape(25.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("UTAZÁSI AKTIVITÁS", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 0.6.sp)
                    Text(
                        when (summary.period) {
                            PeriodType.WEEK -> "Kilométerek napokra bontva"
                            PeriodType.MONTH -> "Kilométerek hetek szerint"
                            PeriodType.YEAR -> "Kilométerek hónapok szerint"
                        },
                        color = MutedText, fontSize = 11.sp
                    )
                }
                Text(formatNumber(summary.distanceKm) + " km", color = AccentMint, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
            Spacer(Modifier.height(12.dp))
            Surface(color = Color(0xFF202234), shape = RoundedCornerShape(13.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(selectedPoint?.detailLabel ?: "Bökj a grafikon egyik oszlopára",
                        color = if (selectedPoint != null) Color.White else MutedText,
                        fontSize = 11.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    if (selectedPoint != null) {
                        Text(formatNumber(selectedPoint.value) + " km", color = AccentMint, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().height(142.dp).pointerInput(summary.chart) {
                    detectTapGestures { offset ->
                        if (summary.chart.isNotEmpty() && size.width > 0) {
                            selectedIndex = (offset.x / size.width * summary.chart.size).toInt().coerceIn(summary.chart.indices)
                        }
                    }
                },
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                summary.chart.forEachIndexed { index, point ->
                    val fraction = (point.value / maxValue).toFloat().coerceIn(0f, 1f)
                    val targetHeight = (fraction * 112f).coerceAtLeast(if (point.value > 0.0) 5f else 3f)
                    val animatedHeight by animateFloatAsState(targetHeight, animationSpec = tween(650), label = point.label)
                    val isSelected = selectedIndex == index
                    Column(Modifier.weight(1f).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom) {
                        val barModifier = Modifier.width(if (summary.period == PeriodType.YEAR) 12.dp else 18.dp)
                            .height(animatedHeight.dp).clip(RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp))
                        Box(
                            if (isSelected) barModifier.background(Color(0xFFFFC58C))
                            else barModifier.background(
                                if (point.value > 0.0) Brush.verticalGradient(listOf(AccentMint, Color(0xFF7464D6)))
                                else Brush.verticalGradient(listOf(Color(0xFF37394B), Color(0xFF292B3B)))
                            )
                        )
                        Spacer(Modifier.height(9.dp))
                        Text(point.label, color = if (isSelected) Color(0xFFFFC58C) else MutedText,
                            fontSize = if (summary.period == PeriodType.YEAR) 9.sp else 10.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricCard(modifier: Modifier, icon: ImageVector, label: String, value: String, detail: String) {
    Surface(color = CardBackground, shape = RoundedCornerShape(23.dp), modifier = modifier.animateContentSize()) {
        Column(Modifier.padding(16.dp)) {
            Icon(icon, contentDescription = null, tint = AccentPurple, modifier = Modifier.size(20.dp))
            Spacer(Modifier.height(13.dp))
            Text(label, color = MutedText, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp, maxLines = 1)
            Spacer(Modifier.height(4.dp))
            Text(value, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, color = MutedText, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ModesCard(summary: TimelineSummary) {
    val total = summary.modes.sumOf { it.distanceKm }.coerceAtLeast(0.001)
    Surface(color = CardBackground, shape = RoundedCornerShape(25.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Text("HOGYAN UTAZTÁL?", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 0.6.sp)
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth().height(9.dp).clip(CircleShape).background(Color(0xFF292B3D))) {
                summary.modes.forEach { mode ->
                    Box(
                        Modifier.weight((mode.distanceKm / total).toFloat().coerceAtLeast(0.015f))
                            .fillMaxSize().background(modeColor(mode.key))
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            summary.modes.take(5).forEach { mode ->
                Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(modeColor(mode.key)))
                    Spacer(Modifier.width(10.dp))
                    Icon(modeIcon(mode.key), tint = Color.White.copy(alpha = 0.85f), contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(9.dp))
                    Text(mode.label, color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text(formatNumber(mode.distanceKm) + " km", color = MutedText, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun ProfileInsightsCard(profile: com.xxbwarsxx.timelinewrapped.data.TimelineProfile) {
    val trips = profile.frequentTrips.sortedByDescending { it.confidence }.take(3)
    val affinities = profile.travelModeAffinities.sortedByDescending { it.affinity }.take(3)
    Surface(color = CardBackground, shape = RoundedCornerShape(25.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("UTAZÁSI SZOKÁSAID", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 0.5.sp)
                Text(
                    profile.frequentTrips.size.toString() + " visszatérő útvonal a Google profilja alapján",
                    color = MutedText, fontSize = 11.sp
                )
            }
            trips.forEachIndexed { index, trip ->
                val direction = when (trip.commuteDirection) {
                    "COMMUTE_DIRECTION_HOME_TO_WORK" -> "Otthon → munkahely"
                    "COMMUTE_DIRECTION_WORK_TO_HOME" -> "Munkahely → otthon"
                    else -> "Visszatérő útvonal"
                }
                val mainMode = trip.modeDistribution.maxByOrNull { it.rate }?.mode
                val modeLabel = mainMode?.let {
                    com.xxbwarsxx.timelinewrapped.domain.TimelineAnalytics.modeInfo(
                        com.xxbwarsxx.timelinewrapped.domain.TimelineAnalytics.normaliseMode(it)
                    ).first
                } ?: "Vegyes közlekedés"
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(direction, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text((trip.confidence * 100).toInt().coerceIn(0, 100).toString() + "%",
                            color = AccentMint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "Indulás kb. " + formatClock(trip.startTimeMinutes) +
                            "  ·  " + trip.durationMinutes + " perc  ·  " + modeLabel,
                        color = MutedText, fontSize = 10.sp
                    )
                }
                if (index != trips.lastIndex || affinities.isNotEmpty()) {
                    androidx.compose.material3.HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                }
            }

            if (affinities.isNotEmpty()) {
                Text("JELLEMZŐ KÖZLEKEDÉSI MÓDOK", color = MutedText, fontSize = 9.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
                affinities.forEach { affinity ->
                    val label = com.xxbwarsxx.timelinewrapped.domain.TimelineAnalytics.modeInfo(
                        com.xxbwarsxx.timelinewrapped.domain.TimelineAnalytics.normaliseMode(affinity.mode)
                    ).first
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, color = Color.White, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        Text((affinity.affinity * 100).toInt().coerceIn(0, 100).toString() + "%",
                            color = AccentPurple, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun JourneyMemoriesCard(memories: List<JourneyMemory>) {
    val furthest = memories.maxByOrNull { it.distanceFromOriginKm } ?: return
    val highlights = memories.sortedByDescending { it.distanceFromOriginKm }.take(3)
    Surface(color = CardBackground, shape = RoundedCornerShape(25.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("HOSSZABB UTAZÁSOK", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(memories.size.toString() + " út a Google által felismert utazási emlékek között",
                    color = MutedText, fontSize = 11.sp)
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text("LEGTÁVOLABBI ÚT", color = MutedText, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
                    Text(formatNumber(furthest.distanceFromOriginKm) + " km", color = AccentMint, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Text("távolság az indulási ponttól", color = MutedText, fontSize = 10.sp)
                }
                Text(furthest.destinationCount.toString() + " célállomás", color = AccentPurple, fontSize = 11.sp)
            }
            androidx.compose.material3.HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
            highlights.forEach { memory ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        memory.start?.atZone(java.time.ZoneId.systemDefault())
                            ?.format(DateTimeFormatter.ofPattern("yyyy. MMM d.", Locale("hu", "HU"))) ?: "Dátum nélkül",
                        color = Color.White, fontSize = 11.sp, modifier = Modifier.weight(1f)
                    )
                    Text(formatNumber(memory.distanceFromOriginKm) + " km",
                        color = MutedText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private fun formatClock(minutes: Int): String {
    val minuteOfDay = ((minutes % 1440) + 1440) % 1440
    return "%02d:%02d".format(Locale.ROOT, minuteOfDay / 60, minuteOfDay % 60)
}

@Composable
private fun PlacesCard(summary: TimelineSummary) {
    Surface(color = CardBackground, shape = RoundedCornerShape(25.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Text("GYAKRAN LÁTOGATOTT HELYEK", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 0.4.sp)
            Spacer(Modifier.height(9.dp))
            summary.topPlaces.forEachIndexed { index, place ->
                Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(30.dp).clip(CircleShape).background(Color(0xFF292642)), contentAlignment = Alignment.Center) {
                        Text((index + 1).toString(), color = AccentPurple, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    Spacer(Modifier.width(11.dp))
                    Text(place.label, color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(place.visits.toString() + "×", color = AccentMint, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }
    }
}

private fun modeColor(key: String): Color = when (key) {
    "WALK" -> Color(0xFF8BDCC5)
    "BIKE" -> Color(0xFFB7A5FF)
    "BUS" -> Color(0xFFFFBD80)
    "TRAIN" -> Color(0xFF76B7FF)
    "CAR" -> Color(0xFFFF8298)
    "AIR" -> Color(0xFFDED68B)
    "WATER" -> Color(0xFF71D9E7)
    else -> Color(0xFF9EA3B9)
}

private fun modeIcon(key: String): ImageVector = when (key) {
    "WALK" -> Icons.Rounded.DirectionsWalk
    "BIKE" -> Icons.Rounded.DirectionsBike
    "BUS" -> Icons.Rounded.DirectionsBus
    "TRAIN" -> Icons.Rounded.Train
    "CAR" -> Icons.Rounded.DirectionsCar
    "AIR" -> Icons.Rounded.Flight
    else -> Icons.Rounded.Route
}

private fun formatNumber(value: Double): String = String.format(Locale("hu", "HU"), "%,.1f", value)

private fun formatDuration(minutes: Long): String {
    if (minutes <= 0L) return "–"
    val hours = minutes / 60
    val remaining = minutes % 60
    return when {
        hours > 0L && remaining > 0L -> hours.toString() + "ó " + remaining + "p"
        hours > 0L -> hours.toString() + "ó"
        else -> remaining.toString() + "p"
    }
}
