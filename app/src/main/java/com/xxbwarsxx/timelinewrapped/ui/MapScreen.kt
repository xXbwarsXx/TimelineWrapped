package com.xxbwarsxx.timelinewrapped.ui

import android.graphics.Color as AndroidColor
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.xxbwarsxx.timelinewrapped.data.RecordKind
import com.xxbwarsxx.timelinewrapped.data.TimelineDataset
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

private data class VisitMapPoint(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val visits: Int
)

@Composable
fun MapScreen(dataset: TimelineDataset) {
    val points = buildVisitPoints(dataset)
    val visitCount = points.sumOf { it.visits }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 102.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("A TE TÉRKÉPED", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            Text("Helyek, ahol már jártál", color = Color(0xFFAAAFC5), fontSize = 13.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MapStatPill(Icons.Rounded.LocationOn, points.size.toString() + " hely")
            MapStatPill(Icons.Rounded.Map, visitCount.toString() + " látogatás")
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
                        Text("Még nincs térképen megjeleníthető hely", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Az exportban a helylátogatásokhoz nem találtam koordinátát. Próbálj meg egy újabb Google Timeline-exportot importálni.",
                            color = Color(0xFFAAAFC5), fontSize = 12.sp, lineHeight = 18.sp
                        )
                    }
                }
            } else {
                val html = createMapHtml(points)
                AndroidView(
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(26.dp)),
                    factory = { context ->
                        WebView(context).apply {
                            setBackgroundColor(AndroidColor.rgb(12, 14, 25))
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.loadsImagesAutomatically = true
                            settings.cacheMode = WebSettings.LOAD_DEFAULT
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.userAgentString = settings.userAgentString + " TimelineWrapped/0.3.0"
                            webChromeClient = WebChromeClient()
                            webViewClient = WebViewClient()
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
        Text("A jelölőkre koppintva megjelenik az adott hely látogatásainak száma.", color = Color(0xFFAAAFC5), fontSize = 11.sp)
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

private fun buildVisitPoints(dataset: TimelineDataset): List<VisitMapPoint> {
    val visits = dataset.records.filter {
        it.kind == RecordKind.VISIT && it.latitude != null && it.longitude != null &&
            it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0
    }
    return visits.groupBy { record ->
        record.placeId?.let { "place:$it" }
            ?: "%.4f,%.4f".format(Locale.US, record.latitude, record.longitude)
    }.map { (_, records) ->
        val first = records.first()
        VisitMapPoint(
            name = first.placeName?.takeIf { it.isNotBlank() } ?: "Látogatott hely",
            latitude = records.mapNotNull { it.latitude }.average(),
            longitude = records.mapNotNull { it.longitude }.average(),
            visits = records.size
        )
    }.sortedByDescending { it.visits }
}

private fun createMapHtml(points: List<VisitMapPoint>): String {
    val json = JSONArray()
    points.forEach { point ->
        json.put(JSONObject().put("name", point.name).put("lat", point.latitude)
            .put("lon", point.longitude).put("visits", point.visits))
    }
    val safeJson = json.toString().replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026")
    return """
<!DOCTYPE html>
<html lang="hu">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no">
<link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css">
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
color:#c1c2d3;background:#0c0e19;font:14px Roboto,Arial,sans-serif}
</style>
<script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
</head>
<body>
<div id="loading">Térkép betöltése…</div><div id="map"></div>
<script>
(function(){
  const points = ${safeJson};
  const loading = document.getElementById('loading');
  if(typeof L==='undefined'){loading.textContent='A térkép betöltéséhez internetkapcsolat szükséges.';return;}
  const map=L.map('map',{zoomControl:false,preferCanvas:true,attributionControl:true});
  L.tileLayer('https://{s}.basemaps.cartocdn.com/dark_all/{z}/{x}/{y}{r}.png',{
    subdomains:'abcd',maxZoom:19,
    attribution:'&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors &copy; CARTO'
  }).addTo(map);
  L.control.zoom({position:'topright'}).addTo(map);
  const bounds=[];
  function escapeHtml(value){return String(value).replace(/[&<>"']/g,function(c){
    return {'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c];});}
  points.forEach(function(point){
    const location=[point.lat,point.lon];bounds.push(location);
    const icon=L.divIcon({className:'tw-marker',
      html:'<div class="tw-pin">'+(point.visits>99?'99+':point.visits)+'</div>',
      iconSize:[42,42],iconAnchor:[21,21]});
    L.marker(location,{icon:icon}).addTo(map).bindPopup(
      '<strong>'+escapeHtml(point.name)+'</strong><br>'+point.visits+' látogatás');
  });
  if(bounds.length===1)map.setView(bounds[0],13);
  else if(bounds.length>1)map.fitBounds(bounds,{padding:[35,35],maxZoom:13});
  else map.setView([47.53,21.63],10);
  loading.style.display='none';setTimeout(function(){map.invalidateSize();},250);
})();
</script>
</body></html>
""".trimIndent()
}
