package com.blinkbot.wear.server

import com.blinkbot.wear.memory.GameHistoryStore
import com.blinkbot.wear.memory.GameItem
import com.blinkbot.wear.memory.MemoryEntry
import com.blinkbot.wear.memory.MemoryStore
import com.blinkbot.wear.settings.ParentSettings
import com.blinkbot.wear.settings.WatchStatus
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class ApiResponse(
    val status: Int,
    val contentType: String,
    val body: String,
    val setCookie: String? = null,
)

interface ParentBackend {
    fun settings(): ParentSettings
    fun updateSettings(settings: ParentSettings)
    fun apiKey(): String
    fun setApiKey(key: String)
    fun status(): WatchStatus
    fun memories(): MemoryStore
    fun games(): GameHistoryStore
    fun stopActiveSession()
}

class SettingsApi(
    private val backend: ParentBackend,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    fun handle(
        method: String,
        path: String,
        headers: Map<String, String>,
        body: String,
        query: Map<String, String> = emptyMap(),
    ): ApiResponse {
        val normalized = path.substringBefore("?").ifBlank { "/" }
        if (normalized == "/" && method.equals("GET", true)) {
            return ApiResponse(200, "text/html; charset=utf-8", PARENT_HTML)
        }
        if (normalized == "/api/login" && method.equals("POST", true)) {
            return login(body)
        }
        if (!authorized(headers, query)) {
            return jsonResponse(401, mapOf("error" to "PIN required"))
        }
        return when {
            normalized == "/api/status" && method.equals("GET", true) ->
                ApiResponse(200, "application/json", json.encodeToString(backend.status().toDto()))
            normalized == "/api/session/stop" && method.equals("POST", true) -> {
                backend.stopActiveSession()
                jsonResponse(200, mapOf("ok" to "stopped"))
            }
            normalized == "/api/settings" && method.equals("GET", true) ->
                ApiResponse(200, "application/json", json.encodeToString(publicSettings()))
            normalized == "/api/settings" && method.equals("POST", true) -> updateSettings(body)
            normalized == "/api/key" && method.equals("POST", true) -> updateKey(body)
            normalized == "/api/memories" && method.equals("GET", true) ->
                ApiResponse(200, "application/json", json.encodeToString(backend.memories().getMemories()))
            normalized == "/api/memories" && method.equals("POST", true) -> saveMemories(body)
            normalized == "/api/memories" && method.equals("DELETE", true) -> {
                backend.memories().clear()
                jsonResponse(200, mapOf("ok" to "cleared"))
            }
            normalized == "/api/games" && method.equals("GET", true) ->
                ApiResponse(200, "application/json", json.encodeToString(backend.games().all()))
            normalized == "/api/games" && method.equals("POST", true) -> saveGames(body)
            normalized == "/api/games" && method.equals("DELETE", true) -> {
                backend.games().clear()
                jsonResponse(200, mapOf("ok" to "cleared"))
            }
            else -> jsonResponse(404, mapOf("error" to "not found"))
        }
    }

    private fun login(body: String): ApiResponse {
        val pin = readString(body, "pin")
        return if (pin == backend.settings().parentPin) {
            ApiResponse(
                status = 200,
                contentType = "application/json",
                body = """{"ok":true}""",
                setCookie = "blink_pin=$pin; Path=/; HttpOnly",
            )
        } else {
            jsonResponse(403, mapOf("error" to "wrong PIN"))
        }
    }

    private fun authorized(headers: Map<String, String>, query: Map<String, String>): Boolean {
        val expected = backend.settings().parentPin
        val headerPin = headers.entries.firstOrNull { it.key.equals("X-Blink-Pin", true) }?.value
        val cookie = headers.entries.firstOrNull { it.key.equals("Cookie", true) }?.value.orEmpty()
        val cookiePin = cookie.split(";").map { it.trim() }.firstOrNull { it.startsWith("blink_pin=") }?.substringAfter("=")
        val queryPin = query["pin"]
        return listOf(headerPin, cookiePin, queryPin).any { it == expected }
    }

    private fun publicSettings(): PublicSettings {
        val s = backend.settings()
        val key = backend.apiKey()
        return PublicSettings(
            voice = s.voice,
            eyeColor = s.eyeColor,
            wakeSensitivity = s.wakeSensitivity,
            silenceTimeoutSeconds = s.silenceTimeoutSeconds,
            bluetoothKeepAlive = s.bluetoothKeepAlive,
            quietHoursEnabled = s.quietHoursEnabled,
            quietHoursStart = s.quietHoursStart,
            quietHoursEnd = s.quietHoursEnd,
            quietDimBrightness = s.quietDimBrightness,
            quietMaxVolume = s.quietMaxVolume,
            customPromptAdditions = s.customPromptAdditions,
            parentPin = s.parentPin,
            kioskEnabled = s.kioskEnabled,
            wakeEngine = s.wakeEngine,
            realtimeModel = s.realtimeModel,
            voiceInterrupt = s.voiceInterrupt,
            turnPauseMs = s.turnPauseMs,
            porcupineAccessKeySet = s.porcupineAccessKey.isNotBlank(),
            apiKeyMasked = maskKey(key),
            hasApiKey = key.isNotBlank(),
        )
    }

    private fun updateSettings(body: String): ApiResponse {
        val current = backend.settings()
        val incoming = json.decodeFromString<ParentSettings>(body)
        val obj = json.parseToJsonElement(body).jsonObject
        val merged = incoming.copy(
            voice = obj.stringField("voice") ?: current.voice,
            realtimeModel = obj.stringField("realtimeModel") ?: current.realtimeModel,
            voiceInterrupt = obj.stringField("voiceInterrupt") ?: current.voiceInterrupt,
            turnPauseMs = obj.intField("turnPauseMs") ?: current.turnPauseMs,
            porcupineAccessKey = incoming.porcupineAccessKey.ifBlank { current.porcupineAccessKey },
        ).sanitized()
        backend.updateSettings(merged)
        return ApiResponse(200, "application/json", json.encodeToString(publicSettings()))
    }

    private fun JsonObject.stringField(key: String): String? {
        if (!containsKey(key)) return null
        return this[key]?.jsonPrimitive?.contentOrNull
    }

    private fun JsonObject.intField(key: String): Int? {
        if (!containsKey(key)) return null
        return this[key]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
    }

    private fun updateKey(body: String): ApiResponse {
        val key = readString(body, "apiKey").trim()
        if (key.isBlank()) return jsonResponse(400, mapOf("error" to "apiKey required"))
        backend.setApiKey(key)
        return jsonResponse(200, mapOf("ok" to "saved", "apiKeyMasked" to maskKey(key)))
    }

    private fun saveMemories(body: String): ApiResponse {
        val entries = json.decodeFromString<List<MemoryEntry>>(body)
        backend.memories().replaceAll(entries)
        return ApiResponse(200, "application/json", json.encodeToString(backend.memories().getMemories()))
    }

    private fun saveGames(body: String): ApiResponse {
        val items = json.decodeFromString<List<GameItem>>(body)
        backend.games().replaceAll(items)
        return ApiResponse(200, "application/json", json.encodeToString(backend.games().all()))
    }

    private fun readString(body: String, key: String): String {
        if (body.isBlank()) return ""
        val obj = json.parseToJsonElement(body).jsonObject
        return obj[key]?.jsonPrimitive?.contentOrNull.orEmpty()
    }

    private fun jsonResponse(status: Int, payload: Map<String, String>): ApiResponse {
        val obj = JsonObject(payload.mapValues { kotlinx.serialization.json.JsonPrimitive(it.value) })
        return ApiResponse(status, "application/json", obj.toString())
    }

    companion object {
        fun maskKey(key: String): String {
            if (key.isBlank()) return ""
            if (key.length <= 8) return "********"
            return key.take(3) + "…" + key.takeLast(4)
        }
    }
}

@Serializable
data class PublicSettings(
    val voice: String,
    val eyeColor: String,
    val wakeSensitivity: Float,
    val silenceTimeoutSeconds: Int,
    val bluetoothKeepAlive: Boolean,
    val quietHoursEnabled: Boolean,
    val quietHoursStart: String,
    val quietHoursEnd: String,
    val quietDimBrightness: Float,
    val quietMaxVolume: Float,
    val customPromptAdditions: String,
    val parentPin: String,
    val kioskEnabled: Boolean,
    val wakeEngine: String,
    val realtimeModel: String,
    val voiceInterrupt: String,
    val turnPauseMs: Int,
    val porcupineAccessKeySet: Boolean,
    val apiKeyMasked: String,
    val hasApiKey: Boolean,
)

@Serializable
private data class StatusDto(
    val batteryPercent: Int,
    val charging: Boolean,
    val wifiIp: String,
    val bluetoothSpeaker: String,
    val faceState: String,
    val mood: String,
    val wakeEngine: String,
    val hasApiKey: Boolean,
    val settingsUrl: String,
    val quietHoursActive: Boolean,
    val configuredModel: String,
    val configuredVoice: String,
    val confirmedModel: String,
    val confirmedVoice: String,
    val voiceInterrupt: String,
    val lastError: String,
    val sessionConfigured: Boolean,
)

private fun WatchStatus.toDto() = StatusDto(
    batteryPercent = batteryPercent,
    charging = charging,
    wifiIp = wifiIp,
    bluetoothSpeaker = bluetoothSpeaker,
    faceState = faceState,
    mood = mood,
    wakeEngine = wakeEngine,
    hasApiKey = hasApiKey,
    settingsUrl = settingsUrl,
    quietHoursActive = quietHoursActive,
    configuredModel = configuredModel,
    configuredVoice = configuredVoice,
    confirmedModel = confirmedModel,
    confirmedVoice = confirmedVoice,
    voiceInterrupt = voiceInterrupt,
    lastError = lastError,
    sessionConfigured = sessionConfigured,
)

private val PARENT_HTML = """
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8"/>
  <meta name="viewport" content="width=device-width, initial-scale=1"/>
  <title>Blink Bot Parent Settings</title>
  <style>
    :root { color-scheme: dark; --cyan:#3ddcff; --ink:#e7f7fb; --muted:#8fb4be; --card:#0c1418; --line:#1c333c; --bg:#05080a; }
    body { margin:0; font-family: sans-serif; background:var(--bg); color:var(--ink); }
    main { max-width: 720px; margin: 0 auto; padding: 20px; }
    h1, h2, h3 { color:var(--cyan); }
    label { display:block; margin-top: 12px; font-size: 14px; }
    input:not([type=checkbox]):not([type=hidden]), select, textarea { width:100%; margin-top:6px; padding:10px; border-radius:10px; border:1px solid var(--line); background:#0a1216; color:#fff; box-sizing:border-box; }
    button { width:100%; margin-top:10px; padding:12px; border-radius:999px; border:0; background:var(--cyan); color:#041014; font-weight:700; cursor:pointer; }
    button.quiet { background:transparent; color:var(--muted); border:1px solid var(--line); font-weight:600; }
    button.swatch { width:36px; height:36px; margin:0; padding:0; border-radius:50%; border:2px solid transparent; }
    button.swatch[aria-pressed="true"] { border-color:#fff; box-shadow:0 0 0 2px var(--cyan); }
    label.check { display:flex; align-items:center; gap:10px; margin-top:14px; }
    label.check input { width:18px; height:18px; margin:0; accent-color:var(--cyan); flex:0 0 auto; }
    .card { background:var(--card); border:1px solid var(--line); border-radius:16px; padding:16px; margin:16px 0; }
    .row { display:flex; gap:12px; }
    .row > div { flex:1; }
    .muted { color:var(--muted); font-size:13px; }
    .live-grid { display:grid; gap:8px; margin: 8px 0 12px; }
    .live-grid div { background:#0a1216; border-radius:10px; padding:10px 12px; }
    .live-grid strong { display:block; color:var(--cyan); font-size:12px; letter-spacing:.04em; text-transform:uppercase; }
    .swatches { display:flex; flex-wrap:wrap; gap:10px; margin-top:8px; }
    .entry { background:#0a1216; border-radius:12px; padding:10px 12px; margin-top:8px; }
    .entry strong { color:var(--cyan); }
    .entry span { display:block; margin-top:4px; }
  </style>
</head>
<body>
<main>
  <h1>Blink Bot</h1>
  <p class="muted">Parent settings stay on your home Wi-Fi. The OpenAI key never leaves this watch except to call OpenAI.</p>
  <div class="card" id="loginCard">
    <label>Parent PIN</label>
    <input id="pin" type="password" inputmode="numeric" maxlength="4"/>
    <button onclick="login()">Unlock</button>
    <p id="loginMsg" class="muted"></p>
  </div>
  <div id="app" style="display:none">
    <div class="card">
      <h2>Live status</h2>
      <div class="live-grid">
        <div><strong>Model</strong> <span id="liveModel">…</span></div>
        <div><strong>Voice</strong> <span id="liveVoice">…</span></div>
        <div><strong>Voice interrupt</strong> <span id="liveInterrupt">…</span></div>
        <div><strong>Prompt</strong> <span id="livePrompt">…</span></div>
        <div id="liveErrorWrap" style="display:none"><strong>Last error</strong> <span id="liveError"></span></div>
      </div>
      <div class="live-grid" id="status">
        <div><strong>Battery</strong> <span id="statusBattery">…</span></div>
        <div><strong>Wi-Fi</strong> <span id="statusWifi">…</span></div>
        <div><strong>Speaker</strong> <span id="statusSpeaker">…</span></div>
        <div><strong>Face</strong> <span id="statusFace">…</span></div>
        <div><strong>Settings page</strong> <span id="statusUrl">…</span></div>
      </div>
      <p id="wakeStatus" class="muted">Wake engine: …</p>
      <button onclick="stopSession()">Stop Active Session</button>
      <p id="stopMsg" class="muted"></p>
    </div>
    <div class="card">
      <h2>OpenAI API key</h2>
      <p class="muted" id="keyMask"></p>
      <input id="apiKey" type="password" placeholder="sk-..."/>
      <button onclick="saveKey()">Save API key</button>
    </div>
    <div class="card">
      <h2>Companion</h2>
      <label>Voice</label>
      <select id="voice"></select>
      <label>Eye color</label>
      <input id="eyeColor" type="hidden"/>
      <div class="swatches" id="eyeSwatches"></div>
      <label>Wake sensitivity <span id="sensVal"></span></label>
      <input id="wakeSensitivity" type="range" min="0" max="1" step="0.05"/>
      <label>Silence timeout (seconds)</label>
      <input id="silenceTimeoutSeconds" type="number" min="6" max="60"/>
      <label>Wake engine</label>
      <select id="wakeEngine">
        <option value="sherpa">Sherpa-ONNX Nova (bundled, offline)</option>
      </select>
      <p class="muted">Wake word runs on the watch. No speech service, Picovoice key, or OpenAI usage while idle.</p>
      <label>Realtime model</label>
      <select id="realtimeModel">
        <option value="gpt-realtime-2.1-mini">gpt-realtime-2.1-mini (Default — fast, low cost)</option>
        <option value="gpt-realtime-2.1">gpt-realtime-2.1 (Full flagship)</option>
        <option value="gpt-realtime">gpt-realtime</option>
        <option value="gpt-realtime-mini">gpt-realtime-mini</option>
        <option value="gpt-4o-realtime-preview">gpt-4o-realtime-preview</option>
        <option value="gpt-4o-mini-realtime-preview">gpt-4o-mini-realtime-preview</option>
        <option value="custom">Custom model ID</option>
      </select>
      <label>Custom model ID</label>
      <input id="customRealtimeModel" placeholder="Leave blank to use the preset"/>
      <label>Voice interrupt (barge-in)</label>
      <select id="voiceInterrupt">
        <option value="on">On (Auto with echo guard)</option>
        <option value="off">Off (Tap only)</option>
      </select>
      <label>Pause before Nova replies</label>
      <select id="turnPauseMs">
        <option value="1000">1.0s</option>
        <option value="1500">1.5s (default)</option>
        <option value="2000">2.0s</option>
        <option value="2500">2.5s</option>
      </select>
      <p class="muted">Tap-to-interrupt always works. Voice interrupt listens for a sustained voice over Nova without sending speaker echo to OpenAI.</p>
      <label class="check"><input id="bluetoothKeepAlive" type="checkbox"/> Bluetooth speaker keep-alive</label>
      <label class="check"><input id="kioskEnabled" type="checkbox"/> Kiosk / lock task</label>
      <label>Parent PIN</label>
      <input id="parentPin" maxlength="4"/>
      <label>Custom prompt additions</label>
      <textarea id="customPromptAdditions" rows="4"></textarea>
      <h3>Quiet hours</h3>
      <label class="check"><input id="quietHoursEnabled" type="checkbox"/> Enable quiet hours</label>
      <div class="row">
        <div><label>Start</label><input id="quietHoursStart" placeholder="19:30"/></div>
        <div><label>End</label><input id="quietHoursEnd" placeholder="07:00"/></div>
      </div>
      <button onclick="saveSettings()">Save settings</button>
      <p id="saveMsg" class="muted"></p>
    </div>
    <div class="card">
      <h2>Memories</h2>
      <div id="memoryList"></div>
      <button onclick="saveMemories()">Save memories</button>
      <button class="quiet" onclick="clearMemories()">Clear memories</button>
    </div>
    <div class="card">
      <h2>Game history</h2>
      <div id="gameList"></div>
      <button onclick="saveGames()">Save game history</button>
      <button class="quiet" onclick="clearGames()">Clear game history</button>
    </div>
  </div>
</main>
<script>
const voices = ["coral","verse","sage","shimmer","ballad","ash","alloy","echo","marin","cedar"];
const colors = [
  ["amber","#ffb020"],["cyan","#3ddcff"],["emerald","#3dffb0"],["lavender","#c9a0ff"],
  ["coral","#ff7a6e"],["gold","#ffd56a"],["rose","#ff8ad4"],["ice","#e8f6ff"]
];
function fillSelect(id, values){ const el=document.getElementById(id); el.innerHTML=values.map(v=>"<option>"+v+"</option>").join(""); }
fillSelect("voice", voices);
function paintSwatches(selected){
  const host=document.getElementById("eyeSwatches");
  host.innerHTML=colors.map(pair=>{
    const on = pair[0]===selected ? "true" : "false";
    return "<button type='button' class='swatch' data-color='"+pair[0]+"' aria-pressed='"+on+"' aria-label='"+pair[0]+"' style='background:"+pair[1]+"'></button>";
  }).join("");
  host.querySelectorAll("button").forEach(btn=>btn.onclick=()=>{
    document.getElementById("eyeColor").value=btn.dataset.color;
    paintSwatches(btn.dataset.color);
  });
}
function escapeHtml(value){
  return String(value??"").replace(/[&<>"']/g, ch=>({"&":"&amp;","<":"&lt;",">":"&gt;","\"":"&quot;","'":"&#39;"}[ch]));
}
function renderMemories(entries){
  const host=document.getElementById("memoryList");
  if(!entries.length){ host.innerHTML="<p class='muted'>No memories saved yet.</p>"; return; }
  host.innerHTML=entries.map((entry, index)=>"<div class='entry' data-index='"+index+"' data-updated='"+entry.updatedAtMs+"'><strong>"+escapeHtml(entry.category)+" · "+escapeHtml(entry.key)+"</strong><input data-field='value' value='"+escapeHtml(entry.value)+"'/><input type='hidden' data-field='category' value='"+escapeHtml(entry.category)+"'/><input type='hidden' data-field='key' value='"+escapeHtml(entry.key)+"'/></div>").join("");
}
function renderGames(items){
  const host=document.getElementById("gameList");
  if(!items.length){ host.innerHTML="<p class='muted'>No game history yet.</p>"; return; }
  host.innerHTML=items.map((item, index)=>"<div class='entry' data-index='"+index+"' data-logged='"+item.loggedAtMs+"'><strong>"+escapeHtml(item.game)+"</strong><input data-field='item' value='"+escapeHtml(item.item)+"'/><input type='hidden' data-field='game' value='"+escapeHtml(item.game)+"'/></div>").join("");
}
function readEntries(hostId, stampName, stampAttr){
  return [...document.querySelectorAll("#"+hostId+" .entry")].map(row=>{
    const item={};
    row.querySelectorAll("[data-field]").forEach(field=> item[field.dataset.field]=field.value);
    item[stampName]=Number(row.getAttribute(stampAttr)||0);
    return item;
  });
}
async function login(){
  const pin=document.getElementById("pin").value;
  const res=await fetch("/api/login",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({pin})});
  if(!res.ok){ document.getElementById("loginMsg").textContent="Wrong PIN"; return; }
  document.getElementById("loginCard").style.display="none";
  document.getElementById("app").style.display="block";
  await refresh();
}
async function api(path, opts){ return fetch(path, Object.assign({credentials:"include"}, opts||{})); }
function confirmedLabel(configured, confirmed){
  const current = configured || "unknown";
  if (confirmed) return current + " (configured) · OpenAI confirmed " + confirmed;
  return current + " (configured) · waiting for OpenAI confirmation";
}
function selectedRealtimeModel(){
  const preset = document.getElementById("realtimeModel").value;
  const custom = document.getElementById("customRealtimeModel").value.trim();
  if (preset === "custom") return custom;
  return preset;
}
async function refresh(){
  const status=await (await api("/api/status")).json();
  document.getElementById("liveModel").textContent=confirmedLabel(status.configuredModel, status.confirmedModel);
  document.getElementById("liveVoice").textContent=confirmedLabel(status.configuredVoice, status.confirmedVoice);
  document.getElementById("liveInterrupt").textContent=status.voiceInterrupt||"on";
  document.getElementById("livePrompt").textContent=status.sessionConfigured?"(prompt active)":"(prompt NOT applied!)";
  const lastError=(status.lastError||"").trim();
  document.getElementById("liveErrorWrap").style.display=lastError?"block":"none";
  document.getElementById("liveError").textContent=lastError;
  document.getElementById("statusBattery").textContent=(status.batteryPercent??"?")+"%"+(status.charging?" · charging":"");
  document.getElementById("statusWifi").textContent=status.wifiIp||"unknown";
  document.getElementById("statusSpeaker").textContent=status.bluetoothSpeaker||"watch speaker";
  document.getElementById("statusFace").textContent=(status.faceState||"idle")+" · "+(status.mood||"neutral")+(status.quietHoursActive?" · quiet hours":"");
  document.getElementById("statusUrl").textContent=status.settingsUrl||"";
  document.getElementById("wakeStatus").textContent="Wake engine: "+(status.wakeEngine||"unknown");
  const s=await (await api("/api/settings")).json();
  document.getElementById("keyMask").textContent=s.hasApiKey?("Saved key: "+s.apiKeyMasked):"No API key saved yet.";
  for (const k of ["voice","eyeColor","wakeSensitivity","silenceTimeoutSeconds","quietHoursStart","quietHoursEnd","customPromptAdditions","parentPin","wakeEngine"]) {
    document.getElementById(k).value=s[k];
  }
  paintSwatches(s.eyeColor);
  document.getElementById("sensVal").textContent=s.wakeSensitivity;
  const presets=["gpt-realtime-2.1-mini","gpt-realtime-2.1","gpt-realtime","gpt-realtime-mini","gpt-4o-realtime-preview","gpt-4o-mini-realtime-preview"];
  if(presets.includes(s.realtimeModel)){
    document.getElementById("realtimeModel").value=s.realtimeModel;
    document.getElementById("customRealtimeModel").value="";
  } else {
    document.getElementById("realtimeModel").value="custom";
    document.getElementById("customRealtimeModel").value=s.realtimeModel||"";
  }
  document.getElementById("voiceInterrupt").value=s.voiceInterrupt||"on";
  document.getElementById("turnPauseMs").value=String(s.turnPauseMs||1500);
  document.getElementById("bluetoothKeepAlive").checked=s.bluetoothKeepAlive;
  document.getElementById("kioskEnabled").checked=s.kioskEnabled;
  document.getElementById("quietHoursEnabled").checked=s.quietHoursEnabled;
  renderMemories(await (await api("/api/memories")).json());
  renderGames(await (await api("/api/games")).json());
}
async function stopSession(){
  const res=await api("/api/session/stop",{method:"POST"});
  document.getElementById("stopMsg").textContent=res.ok?"Session stopped.":"Could not stop the session.";
  await refresh();
}
async function saveKey(){
  await api("/api/key",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({apiKey:document.getElementById("apiKey").value})});
  document.getElementById("apiKey").value="";
  await refresh();
}
async function saveSettings(){
  const body={
    voice:document.getElementById("voice").value,
    eyeColor:document.getElementById("eyeColor").value,
    wakeSensitivity:parseFloat(document.getElementById("wakeSensitivity").value),
    silenceTimeoutSeconds:parseInt(document.getElementById("silenceTimeoutSeconds").value,10),
    bluetoothKeepAlive:document.getElementById("bluetoothKeepAlive").checked,
    quietHoursEnabled:document.getElementById("quietHoursEnabled").checked,
    quietHoursStart:document.getElementById("quietHoursStart").value,
    quietHoursEnd:document.getElementById("quietHoursEnd").value,
    quietDimBrightness:0.18, quietMaxVolume:0.35,
    customPromptAdditions:document.getElementById("customPromptAdditions").value,
    parentPin:document.getElementById("parentPin").value,
    kioskEnabled:document.getElementById("kioskEnabled").checked,
    wakeEngine:document.getElementById("wakeEngine").value,
    realtimeModel:selectedRealtimeModel(),
    voiceInterrupt:document.getElementById("voiceInterrupt").value||"on",
    turnPauseMs:parseInt(document.getElementById("turnPauseMs").value,10)||1500,
    porcupineAccessKey:""
  };
  const res=await api("/api/settings",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(body)});
  if(!res.ok){ document.getElementById("saveMsg").textContent="Could not save."; return; }
  const saved=await res.json();
  document.getElementById("saveMsg").textContent="Saved. Model "+saved.realtimeModel+", voice "+saved.voice+", voice interrupt "+(saved.voiceInterrupt||"on")+", pause "+((saved.turnPauseMs||1500)/1000).toFixed(1)+"s.";
  await refresh();
}
async function saveMemories(){ await api("/api/memories",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(readEntries("memoryList","updatedAtMs","data-updated"))}); await refresh(); }
async function clearMemories(){ if(!confirm("Clear every saved memory? This cannot be undone.")) return; await api("/api/memories",{method:"DELETE"}); await refresh(); }
async function saveGames(){ await api("/api/games",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(readEntries("gameList","loggedAtMs","data-logged"))}); await refresh(); }
async function clearGames(){ if(!confirm("Clear the whole game history? This cannot be undone.")) return; await api("/api/games",{method:"DELETE"}); await refresh(); }
document.getElementById("wakeSensitivity").addEventListener("input", e=> document.getElementById("sensVal").textContent=e.target.value);
</script>
</body>
</html>
"""
