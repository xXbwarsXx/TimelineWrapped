package com.xxbwarsxx.timelinewrapped.ui

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.xxbwarsxx.timelinewrapped.data.GooglePlaceResolver
import com.xxbwarsxx.timelinewrapped.data.RecordKind
import com.xxbwarsxx.timelinewrapped.data.TimelineDataset
import com.xxbwarsxx.timelinewrapped.data.TimelineRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private data class VisitMapPoint(
    val placeId: String?,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val visits: Int
)

private const val ADDRESS_CACHE_PREFIX = "google_place_address_"

@Composable
fun MapScreen(dataset: TimelineDataset) {
    val context = LocalContext.current
    val preferences = remember {
        context.getSharedPreferences("timeline_map", android.content.Context.MODE_PRIVATE)
    }
    val scope = rememberCoroutineScope()

    var apiKey by remember {
        mutableStateOf(preferences.getString("google_geocoding_key", "").orEmpty())
    }
    var addressCache by remember {
        mutableStateOf(
            preferences.all.entries
                .filter { it.key.startsWith(ADDRESS_CACHE_PREFIX) && it.value is String }
                .associate { it.key.removePrefix(ADDRESS_CACHE_PREFIX) to (it.value as String) }
        )
    }

    var showRoutes by remember { mutableStateOf(false) }
    var showAddressDialog by remember { mutableStateOf(false) }
    var keyInput by remember { mutableStateOf(apiKey) }
    var resolvingAddresses by remember { mutableStateOf(false) }
    var resolvedThisRun by remember { mutableIntStateOf(0) }
    var totalToResolve by remember { mutableIntStateOf(0) }
    var addressError by remember { mutableStateOf<String?>(null) }

    val points = remember(dataset, addressCache) {
        buildVisitPoints(dataset, addressCache)
    }
    val visitCount = points.sumOf { it.visits }
    val routePointCount = dataset.routePaths.sumOf { it.points.size }
    val unresolvedCount = points.count { !it.placeId.isNullOrBlank() && it.placeId !in addressCache }
    val html = remember(points, dataset.routePaths, showRoutes) {
        createMapHtml(points, dataset.routePaths, showRoutes)
    }

    fun startAddressLookup(key: String) {
        val missingIds = points.mapNotNull { it.placeId }
            .distinct()
            .filterNot { addressCache.containsKey(it) }

        if (missingIds.isEmpty()) {
            addressError = "Minden Google-helyhez van már mentett cím."
            return
        }

        scope.launch {
            resolvingAddresses = true
            addressError = null
            resolvedThisRun = 0
            totalToResolve = missingIds.size
            var newlyResolved = emptyMap<String, String>()
            var firstError: String? = null

            try {
                for (batch in missingIds.chunked(4)) {
                    val results = coroutineScope {
                        batch.map { placeId ->
                            async(Dispatchers.IO) {
                                placeId to runCatching {
                                    GooglePlaceResolver.resolveAddress(placeId, key)
                                }
                            }
                        }.awaitAll()
                    }

                    val batchAddresses = results.mapNotNull { (placeId, result) ->
                        result.getOrNull()?.let { address -> placeId to address }
                    }.toMap()

                    if (batchAddresses.isNotEmpty()) {
                        val editor = preferences.edit()
                        batchAddresses.forEach { (placeId, address) ->
                            editor.putString(ADDRESS_CACHE_PREFIX + placeId, address)
                        }
                        editor.apply()
                        newlyResolved = newlyResolved + batchAddresses
                        addressCache = addressCache + batchAddresses
                    }

                    if (firstError == null) {
                        firstError = results.firstNotNullOfOrNull { (_, result) ->
                            result.exceptionOrNull()?.message
                        }
                    }

                    resolvedThisRun += batch.size
                    if (batchAddresses.isEmpty() && firstError != null) {
                        addressError = firstError
                        break
                    }
                }

                addressError = when {
                    newlyResolved.isNotEmpty() && firstError != null ->
                        "Elmentve ${newlyResolved.size} cím. Néhány helyhez nem érkezett cím: $firstError"
                    newlyResolved.isNotEmpty() ->
                        "${newlyResolved.size} cím sikeresen feloldva és elmentve ezen az eszközön."
                    addressError != null -> addressError
                    else -> firstError ?: "Nem érkezett cím a Google-től."
                }
            } finally {
                resolvingAddresses = false
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp)
            .padding(top = 14.dp, bottom = 102.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("A TE TÉRKÉPED", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            Text("Helyek és útvonalak, ahol már jártál", color = Color(0xFFAAAFC5), fontSize = 13.sp)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            MapStatPill(Icons.Rounded.LocationOn, points.size.toString() + " hely")
            MapStatPill(Icons.Rounded.Map, visitCount.toString() + " látogatás")
        }

        Surface(
            color = if (showRoutes) Color(0xFF302A52) else Color(0xFF202234),
            shape = CircleShape,
            onClick = { showRoutes = !showRoutes }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Route, contentDescription = null,
                    tint = if (showRoutes) Color(0xFFB7A5FF) else Color(0xFFAAAFC5),
                    modifier = Modifier.size(17.dp))
                Text(
                    if (showRoutes) "Útvonalak bekapcsolva" else "Útvonalak megjelenítése",
                    color = if (showRoutes) Color.White else Color(0xFFAAAFC5),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(routePointCount.toString() + " GPS-pont", color = Color(0xFFAAAFC5), fontSize = 10.sp)
            }
        }

        Surface(
            color = Color(0xFF302A52),
            shape = CircleShape,
            onClick = {
                if (apiKey.isBlank()) {
                    keyInput = ""
                    showAddressDialog = true
                } else {
                    startAddressLookup(apiKey)
                }
            }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (resolvingAddresses) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = Color(0xFFB7A5FF)
                    )
                } else {
                    Icon(Icons.Rounded.Search, contentDescription = null,
                        tint = Color(0xFFB7A5FF), modifier = Modifier.size(17.dp))
                }
                Text(
                    if (resolvingAddresses) "Címek feloldása: $resolvedThisRun/$totalToResolve"
                    else "Címek feloldása",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (!resolvingAddresses) {
                    Text(
                        if (unresolvedCount == 0) "kész" else "$unresolvedCount hátra",
                        color = Color(0xFFAAAFC5),
                        fontSize = 10.sp
                    )
                }
            }
        }

        if (apiKey.isNotBlank() && !resolvingAddresses) {
            TextButton(onClick = {
                keyInput = apiKey
                showAddressDialog = true
            }) {
                Text("Google API-kulcs módosítása", color = Color(0xFFAAAFC5), fontSize = 10.sp)
            }
        }

        addressError?.let {
            Text(
                it,
                color = if (it.contains("sikeresen") || it.contains("Elmentve")) Color(0xFF85E4CF) else Color(0xFFFFA0A8),
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
        }

        Surface(
            modifier = Modifier.fillMaxWidth().weight(1f),
            color = Color(0xFF141625),
            shape = RoundedCornerShape(26.dp)
        ) {
            if (points.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Map, contentDescription = null, tint = Color(0xFFB7A5FF), modifier = Modifier.size(42.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("Nem találtam helykoordinátákat", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Ellenőrizd, hogy a Google Timeline-exportot importáltad-e. Az útvonalak ettől függetlenül tartalmazhatnak GPS-pontokat.",
                            color = Color(0xFFAAAFC5), fontSize = 12.sp, lineHeight = 18.sp
                        )
                    }
                }
            } else {
                AndroidView(
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(26.dp)),
                    factory = { webContext ->
                        WebView(webContext).apply {
                            setBackgroundColor(AndroidColor.rgb(12, 14, 25))
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.loadsImagesAutomatically = true
                            settings.cacheMode = WebSettings.LOAD_DEFAULT
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            settings.userAgentString = settings.userAgentString + " TimelineWrapped/0.5.0"
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun onReceivedError(
                                    view: WebView,
                                    request: android.webkit.WebResourceRequest,
                                    error: android.webkit.WebResourceError
                                ) {
                                    if (request.isForMainFrame) {
                                        view.evaluateJavascript(
                                            "window.__showMapError && window.__showMapError('A térképoldal betöltése sikertelen. Ellenőrizd az internetkapcsolatot.');",
                                            null
                                        )
                                    }
                                }
                            }
                            tag = html.hashCode()
                            loadDataWithBaseURL("https://timelinewrapped.local/", html, "text/html", "UTF-8", null)
                        }
                    },
                    update = { webView ->
                        if (webView.tag != html.hashCode()) {
                            webView.tag = html.hashCode()
                            webView.loadDataWithBaseURL("https://timelinewrapped.local/", html, "text/html", "UTF-8", null)
                        }
                    }
                )
            }
        }

        Text(
            "A jelölőkre koppintva megjelenik a hely és a látogatások száma. A térképcsempék betöltéséhez internetkapcsolat szükséges.",
            color = Color(0xFFAAAFC5), fontSize = 11.sp, lineHeight = 16.sp
        )
    }

    if (showAddressDialog) {
        AlertDialog(
            onDismissRequest = { showAddressDialog = false },
            title = { Text("Helynevek és címek feloldása") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Az exportod 313 különböző Google Place ID-t tartalmaz. Ezekből a Google Geocoding API magyar neveket és címeket tud visszaadni.")
                    Text("A lekérés csak a gomb megnyomásakor indul. A Google megkapja a helyazonosítókat; az eredményeket az alkalmazás ezen a telefonon gyorsítótárazza.")
                    Text("Ehhez Google Cloud projekt, bekapcsolt Geocoding API, API-kulcs és számlázási fiók szükséges. A kulcsot ne oszd meg.")
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Google Geocoding API-kulcs") },
                        visualTransformation = PasswordVisualTransformation()
                    )
                    TextButton(onClick = {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://console.cloud.google.com/google/maps-apis/api-list"))
                        )
                    }) {
                        Text("Google Cloud Console megnyitása")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = keyInput.isNotBlank() && !resolvingAddresses,
                    onClick = {
                        apiKey = keyInput.trim()
                        preferences.edit().putString("google_geocoding_key", apiKey).apply()
                        showAddressDialog = false
                        startAddressLookup(apiKey)
                    }
                ) { Text("Mentés és címek lekérése") }
            },
            dismissButton = {
                TextButton(onClick = { showAddressDialog = false }) { Text("Mégse") }
            }
        )
    }
}

@Composable
private fun MapStatPill(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
    Surface(color = Color(0xFF202234), shape = CircleShape) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(icon, contentDescription = null, tint = Color(0xFFB7A5FF), modifier = Modifier.size(16.dp))
            Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
    }
}

private fun buildVisitPoints(
    dataset: TimelineDataset,
    addresses: Map<String, String>
): List<VisitMapPoint> {
    val visits = dataset.records.filter {
        it.kind == RecordKind.VISIT && it.latitude != null && it.longitude != null &&
            it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0
    }

    return visits.groupBy { record ->
        record.placeId?.let { "place:$it" }
            ?: "%.4f,%.4f".format(Locale.US, record.latitude, record.longitude)
    }.entries.mapIndexed { index, entry ->
        val records = entry.value
        val first = records.first()
        val latitude = records.mapNotNull { it.latitude }.average()
        val longitude = records.mapNotNull { it.longitude }.average()
        val profilePlace = dataset.profile.frequentPlaces
            .firstOrNull { it.placeId != null && it.placeId == first.placeId }
            ?: dataset.profile.frequentPlaces
                .filter { it.label != null && it.latitude != null && it.longitude != null }
                .minByOrNull { distanceMeters(latitude, longitude, it.latitude!!, it.longitude!!) }
                ?.takeIf { distanceMeters(latitude, longitude, it.latitude!!, it.longitude!!) <= 100.0 }

        val profileLabel = when (profilePlace?.label?.uppercase(Locale.ROOT)) {
            "HOME" -> "Otthon (becsült)"
            "WORK" -> "Munkahely (becsült)"
            else -> null
        }
        VisitMapPoint(
            placeId = first.placeId,
            name = first.placeId?.let { addresses[it] }
                ?: profileLabel
                ?: first.placeName?.takeIf { it.isNotBlank() }
                ?: "Látogatott hely #${index + 1}",
            latitude = latitude,
            longitude = longitude,
            visits = records.size
        )
    }.sortedByDescending { it.visits }
}

private fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val radius = 6_371_000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).let { it * it } + cos(Math.toRadians(lat1)) *
        cos(Math.toRadians(lat2)) * sin(dLon / 2).let { it * it }
    return radius * 2.0 * atan2(sqrt(a), sqrt(1.0 - a))
}

private fun createMapHtml(
    points: List<VisitMapPoint>,
    routePaths: List<TimelineRoute>,
    showRoutes: Boolean
): String {
    val placeJson = JSONArray()
    points.forEach { point ->
        placeJson.put(
            JSONObject().put("name", point.name).put("lat", point.latitude)
                .put("lon", point.longitude).put("visits", point.visits)
        )
    }
    val safePlaces = placeJson.toString()
        .replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026")

    val routeJson = JSONArray()
    if (showRoutes) {
        routePaths.forEach { route ->
            val routePoints = JSONArray()
            route.points.forEach { point ->
                routePoints.put(JSONArray().put(point.latitude).put(point.longitude))
            }
            routeJson.put(routePoints)
        }
    }
    val safeRoutes = routeJson.toString()
        .replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026")

    return """
<!DOCTYPE html>
<html lang="hu">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no">
<link rel="stylesheet" href="https://cdn.jsdelivr.net/npm/leaflet@1.9.4/dist/leaflet.css"
      onerror="this.onerror=null;this.href='https://unpkg.com/leaflet@1.9.4/dist/leaflet.css'">
<style>
html,body,#map{height:100%;width:100%;margin:0;padding:0;background:#0c0e19}
.leaflet-container{background:#0c0e19;font-family:Roboto,Arial,sans-serif}
.leaflet-control-attribution{background:rgba(9,10,18,.78)!important;color:#b8bdd0!important;font-size:9px!important}
.leaflet-control-attribution a{color:#b7a5ff!important}
.leaflet-control-zoom a{background:#171a2a!important;color:#fff!important;border-color:#30344a!important}
.tw-marker{background:transparent;border:0}
.tw-pin{width:36px;height:36px;border-radius:50%;display:flex;align-items:center;justify-content:center;
color:#21134c;font-weight:800;font-size:12px;background:linear-gradient(145deg,#c7b9ff,#79e5d2);
border:3px solid #111424;box-shadow:0 4px 14px rgba(0,0,0,.45)}
.leaflet-popup-content-wrapper,.leaflet-popup-tip{background:#171a2a;color:#fff}
.leaflet-popup-content{margin:12px 15px;line-height:1.55}
.leaflet-popup-content strong{color:#c8bbff;font-size:14px}
#loading{position:absolute;z-index:1000;inset:0;display:flex;align-items:center;justify-content:center;
flex-direction:column;gap:12px;color:#c1c2d3;background:#0c0e19;font:14px Roboto,Arial,sans-serif;text-align:center;padding:24px}
#retry{display:none;border:0;border-radius:20px;padding:10px 18px;background:#b7a5ff;color:#21134c;font-weight:700}
#tile-warning{position:absolute;z-index:900;left:8px;right:8px;bottom:8px;padding:6px 9px;border-radius:12px;
background:rgba(9,10,18,.85);color:#c1c2d3;font:11px Roboto,Arial,sans-serif;display:none}
</style>
<script>
(function(){
  window.__showMapError = function(message){
    const loading = document.getElementById('loading');
    if (!loading) return;
    loading.style.display='flex';
    loading.innerHTML='<span></span><button id="retry" onclick="location.reload()">Újrapróbálás</button>';
    loading.querySelector('span').textContent=message;
    const retry=document.getElementById('retry');
    if(retry)retry.style.display='inline-block';
  };
  window.onerror=function(message){
    window.__showMapError('A térkép betöltése közben hiba történt: '+String(message));
    return true;
  };
  window.__mapBootTimer=setTimeout(function(){
    const loading = document.getElementById('loading');
    if(loading && loading.style.display!=='none'){
      window.__showMapError('A térkép nem válaszolt. Ellenőrizd az internetkapcsolatot, majd próbáld újra.');
    }
  },18000);
})();
</script>
<script src="https://cdn.jsdelivr.net/npm/leaflet@1.9.4/dist/leaflet.js"
        onerror="this.onerror=null;this.src='https://unpkg.com/leaflet@1.9.4/dist/leaflet.js'"></script>
</head>
<body>
<div id="loading">
  <span>Térkép betöltése…</span>
  <button id="retry" onclick="location.reload()">Újrapróbálás</button>
</div>
<div id="map"></div>
<div id="tile-warning"></div>
<script>
(function(){
  const places = ${safePlaces};
  const routes = ${safeRoutes};
  const loading = document.getElementById('loading');
  const tileWarning = document.getElementById('tile-warning');

  if(typeof L==='undefined'){
    window.__showMapError('A térképkönyvtár nem érhető el. Ellenőrizd az internetkapcsolatot, majd próbáld újra.');
    return;
  }

  const map=L.map('map',{zoomControl:false,preferCanvas:true,attributionControl:true});
  L.control.zoom({position:'topright'}).addTo(map);

  let fallbackUsed=false;
  let tileErrors=0;
  const cartoLayer=L.tileLayer('https://{s}.basemaps.cartocdn.com/dark_all/{z}/{x}/{y}{r}.png',{
    subdomains:'abcd',maxZoom:19,
    attribution:'&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors &copy; CARTO'
  });
  cartoLayer.on('tileerror',function(){
    tileErrors++;
    if(tileErrors>=4 && !fallbackUsed){
      fallbackUsed=true;
      map.removeLayer(cartoLayer);
      tileWarning.style.display='block';
      tileWarning.textContent='Alternatív térképcsempék betöltése…';
      const osm=L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{
        maxZoom:19,
        attribution:'&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors'
      }).addTo(map);
      osm.on('tileload',function(){ tileWarning.style.display='none'; });
      osm.on('tileerror',function(){
        tileWarning.textContent='Az alaptérkép nem érhető el, de a helyjelölők továbbra is használhatók.';
      });
    }
  });
  cartoLayer.addTo(map);

  const bounds=[];
  function escapeHtml(value){
    return String(value).replace(/[&<>"']/g,function(c){
      return {'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c];
    });
  }

  const markers=L.featureGroup();
  places.forEach(function(point){
    const location=[point.lat,point.lon];
    bounds.push(location);
    const icon=L.divIcon({
      className:'tw-marker',
      html:'<div class="tw-pin">'+(point.visits>99?'99+':point.visits)+'</div>',
      iconSize:[42,42],
      iconAnchor:[21,21]
    });
    L.marker(location,{icon:icon}).bindPopup(
      '<strong>'+escapeHtml(point.name)+'</strong><br>'+point.visits+' látogatás'
    ).addTo(markers);
  });
  markers.addTo(map);

  if(routes.length){
    const routeLayer=L.featureGroup();
    routes.forEach(function(route){
      if(route.length<2)return;
      L.polyline(route,{color:'#69d8c5',weight:3,opacity:0.38,smoothFactor:1.6}).addTo(routeLayer);
      route.forEach(function(point){bounds.push(point);});
    });
    routeLayer.addTo(map);
  }

  if(bounds.length===1)map.setView(bounds[0],13);
  else if(bounds.length>1)map.fitBounds(bounds,{padding:[35,35],maxZoom:13});
  else map.setView([47.53,21.63],10);

  clearTimeout(window.__mapBootTimer);
  loading.style.display='none';
  setTimeout(function(){map.invalidateSize();},250);
})();
</script>
</body></html>
""".trimIndent()
}
