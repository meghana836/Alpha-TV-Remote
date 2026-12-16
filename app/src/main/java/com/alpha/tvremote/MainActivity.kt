package com.alpha.tvremote

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import android.graphics.Color
import okhttp3.*
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import javax.net.ssl.*

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("alpha_tv", MODE_PRIVATE) }
    private val client: OkHttpClient by lazy {
        val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
            override fun getAcceptedIssuers() = arrayOf<java.security.cert.X509Certificate>()
            override fun checkClientTrusted(c: Array<java.security.cert.X509Certificate>, a: String) {}
            override fun checkServerTrusted(c: Array<java.security.cert.X509Certificate>, a: String) {}
        })
        val ssl = SSLContext.getInstance("TLS")
        ssl.init(null, trustAll, java.security.SecureRandom())
        OkHttpClient.Builder()
            .sslSocketFactory(ssl.socketFactory, trustAll[0] as X509TrustManager)
            .hostnameVerifier { _, _ -> true }
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .build()
    }

    private var socket: WebSocket? = null
    private var pointerSocket: WebSocket? = null
    private var tvIp = ""
    private var status: TextView? = null
    private var requestId = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
    }

    private fun buildUi() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(22, 26, 22, 22)
            setBackgroundColor(Color.rgb(17, 19, 28))
        }
        fun label(text: String, size: Float, color: Int = Color.WHITE) =
            TextView(this).apply { this.text = text; textSize = size; setTextColor(color); gravity = Gravity.CENTER }
        page.addView(label("ALPHA TV REMOTE", 24f))
        page.addView(label("LG Smart TV • Ad-free", 14f, Color.LTGRAY))
        val ip = EditText(this).apply {
            hint = "TV IP address (example: 192.168.1.25)"
            setHintTextColor(Color.GRAY); setTextColor(Color.WHITE)
            setSingleLine(true); setPadding(14, 8, 14, 8)
            setBackgroundColor(Color.rgb(39, 42, 55))
            setText(prefs.getString("tv_ip", ""))
        }
        page.addView(ip, LinearLayout.LayoutParams(-1, 54).apply { topMargin = 22 })
        val connect = button("CONNECT / PAIR")
        page.addView(connect, LinearLayout.LayoutParams(-1, 50).apply { topMargin = 10 })
        status = label("Not connected", 13f, Color.rgb(190, 195, 210))
        page.addView(status)
        connect.setOnClickListener {
            val value = ip.text.toString().trim()
            if (!value.matches(Regex("""(\d{1,3}\.){3}\d{1,3}"""))) {
                say("Enter the TV's local IP address")
            } else {
                tvIp = value
                prefs.edit().putString("tv_ip", value).apply()
                connectToTv()
            }
        }

        page.addView(label("NAVIGATION", 13f, Color.rgb(185, 170, 255)).apply {
            setPadding(0, 18, 0, 8)
        })
        val up = button("▲")
        val middle = LinearLayout(this).apply { gravity = Gravity.CENTER }
        val left = button("◀"); val ok = button("OK"); val right = button("▶")
        middle.addView(left, squareParams()); middle.addView(ok, squareParams()); middle.addView(right, squareParams())
        page.addView(up, squareParams())
        page.addView(middle)
        page.addView(button("▼").apply { setOnClickListener { key("DOWN") } }, squareParams())
        up.setOnClickListener { key("UP") }
        left.setOnClickListener { key("LEFT") }
        right.setOnClickListener { key("RIGHT") }
        ok.setOnClickListener { key("ENTER") }

        val row1 = LinearLayout(this).apply { gravity = Gravity.CENTER }
        listOf("BACK", "HOME", "MUTE").forEach { name ->
            val b = button(name); b.setOnClickListener {
                when (name) {
                    "BACK" -> key("BACK")
                    "HOME" -> key("HOME")
                    "MUTE" -> command("ssap://audio/setMute", JSONObject().put("mute", true))
                }
            }
            row1.addView(b, LinearLayout.LayoutParams(0, 48, 1f).apply { setMargins(4, 12, 4, 4) })
        }
        page.addView(row1)

        val row2 = LinearLayout(this).apply { gravity = Gravity.CENTER }
        listOf("VOL −", "VOL +", "CH −", "CH +").forEach { name ->
            val b = button(name)
            b.setTextSize(12f)
            b.setOnClickListener {
                when (name) {
                    "VOL −" -> command("ssap://audio/volumeDown")
                    "VOL +" -> command("ssap://audio/volumeUp")
                    "CH −" -> command("ssap://tv/channelDown")
                    "CH +" -> command("ssap://tv/channelUp")
                }
            }
            row2.addView(b, LinearLayout.LayoutParams(0, 48, 1f).apply { setMargins(3, 4, 3, 4) })
        }
        page.addView(row2)
        val bottom = button("POWER OFF")
        bottom.setBackgroundColor(Color.rgb(130, 42, 57))
        bottom.setOnClickListener { command("ssap://system/turnOff") }
        page.addView(bottom, LinearLayout.LayoutParams(-1, 50).apply { topMargin = 14 })
        page.addView(label("Phone and TV must be on the same Wi-Fi network.", 12f, Color.LTGRAY).apply {
            setPadding(0, 14, 0, 0)
        })
        setContentView(ScrollView(this).apply { addView(page) })
    }

    private fun squareParams() = LinearLayout.LayoutParams(62, 54).apply { setMargins(4, 3, 4, 3) }

    private fun button(text: String): Button = Button(this).apply {
        this.text = text
        setTextColor(Color.WHITE)
        textSize = 15f
        isAllCaps = false
        setBackgroundColor(Color.rgb(77, 62, 125))
    }

    private fun say(message: String) {
        runOnUiThread { status?.text = message }
    }

    private fun connectToTv() {
        say("Connecting… accept the pairing prompt on your TV.")
        val request = Request.Builder().url("wss://$tvIp:3001").build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                val payload = JSONObject()
                    .put("pairingType", "PROMPT")
                    .put("forcePairing", false)
                    .put("manifest", JSONObject()
                        .put("manifestVersion", 1)
                        .put("appVersion", "1.0")
                        .put("permissions", org.json.JSONArray(listOf(
                            "CONTROL_AUDIO", "CONTROL_INPUT_JOYSTICK", "CONTROL_INPUT_MEDIA_PLAYBACK",
                            "CONTROL_POWER", "READ_TV_CHANNEL_LIST", "READ_CURRENT_CHANNEL"
                        ))))
                val saved = prefs.getString("client_key", null)
                if (!saved.isNullOrBlank()) payload.put("client-key", saved)
                ws.send(JSONObject().put("type", "register").put("id", "register_0").put("payload", payload).toString())
            }

            override fun onMessage(ws: WebSocket, text: String) {
                try {
                    val msg = JSONObject(text)
                    if (msg.optString("type") == "registered") {
                        val key = msg.optJSONObject("payload")?.optString("client-key")
                        if (!key.isNullOrBlank()) prefs.edit().putString("client_key", key).apply()
                        say("Connected to LG TV")
                        requestPointerSocket()
                    } else if (msg.optString("id").startsWith("pointer_")) {
                        val socketPath = msg.optJSONObject("payload")?.optString("socketPath")
                        if (!socketPath.isNullOrBlank()) {
                            val pointerUrl = when {
                                socketPath.startsWith("ws://") || socketPath.startsWith("wss://") -> socketPath
                                socketPath.startsWith("/") -> "ws://$tvIp:3000$socketPath"
                                else -> "ws://$tvIp:3000/$socketPath"
                            }
                            pointerSocket = client.newWebSocket(
                                Request.Builder().url(pointerUrl).build(),
                                object : WebSocketListener() {
                                    override fun onOpen(webSocket: WebSocket, response: Response) {
                                        say("Ready • LG TV connected")
                                    }
                                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                                        say("TV connected, but navigation channel failed. Volume controls may still work.")
                                    }
                                }
                            )
                        } else {
                            say("Connected. This TV did not provide a navigation socket.")
                        }
                    } else if (msg.optString("type") == "error") {
                        say("TV rejected connection. Try pairing again.")
                    }
                } catch (_: Exception) {}
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                say("Connection failed. Check TV IP and same Wi-Fi.")
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                say("TV disconnected")
            }
        })
    }

    private fun requestPointerSocket() {
        val id = "pointer_${++requestId}"
        socket?.send(JSONObject().put("type", "request").put("id", id)
            .put("uri", "ssap://com.webos.service.networkinput/getPointerInputSocket").toString())
    }

    private fun key(name: String) {
        val ws = pointerSocket
        if (ws == null) {
            say("Connect to the TV first. If navigation does not respond, reconnect and pair.")
            return
        }
        ws.send("type:button\nname:$name\n\n")
    }

    private fun command(uri: String, payload: JSONObject? = null) {
        val id = "cmd_${++requestId}"
        val obj = JSONObject().put("type", "request").put("id", id).put("uri", uri)
        if (payload != null) obj.put("payload", payload)
        socket?.send(obj.toString()) ?: say("Connect to the TV first")
    }

    override fun onDestroy() {
        pointerSocket?.close(1000, "App closed")
        socket?.close(1000, "App closed")
        client.dispatcher.executorService.shutdown()
        super.onDestroy()
    }
}
