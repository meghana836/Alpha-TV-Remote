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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun buildUi() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(28), dp(20), dp(28))
            setBackgroundColor(Color.rgb(17, 19, 28))
        }

        fun label(text: String, size: Float, color: Int = Color.WHITE) =
            TextView(this).apply {
                this.text = text
                textSize = size
                setTextColor(color)
                gravity = Gravity.CENTER
                includeFontPadding = true
            }

        page.addView(label("ALPHA TV REMOTE", 27f), LinearLayout.LayoutParams(-1, dp(48)))
        page.addView(label("LG Smart TV  •  Ad-free", 15f, Color.LTGRAY),
            LinearLayout.LayoutParams(-1, dp(30)))

        val ip = EditText(this).apply {
            hint = "TV IP address (example: 192.168.1.25)"
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            textSize = 16f
            setSingleLine(true)
            setPadding(dp(14), 0, dp(14), 0)
            setBackground(rounded(Color.rgb(39, 42, 55), dp(10)))
            setText(prefs.getString("tv_ip", ""))
        }
        page.addView(ip, LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(22) })

        val connect = button("CONNECT  /  PAIR")
        page.addView(connect, LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(12) })
        status = label("Not connected", 14f, Color.rgb(190, 195, 210))
        page.addView(status, LinearLayout.LayoutParams(-1, dp(42)))

        connect.setOnClickListener {
            val value = ip.text.toString().trim()
            if (!value.matches(Regex("""(\\d{1,3}\\.){3}\\d{1,3}"""))) {
                say("Enter the TV's local IP address")
            } else {
                tvIp = value
                prefs.edit().putString("tv_ip", value).apply()
                connectToTv()
            }
        }

        page.addView(label("NAVIGATION", 13f, Color.rgb(185, 170, 255)),
            LinearLayout.LayoutParams(-1, dp(38)).apply { topMargin = dp(8) })

        val up = button("▲")
        val middle = LinearLayout(this).apply { gravity = Gravity.CENTER }
        val left = button("◀")
        val ok = button("OK")
        val right = button("▶")
        middle.addView(left, squareParams())
        middle.addView(ok, squareParams())
        middle.addView(right, squareParams())
        page.addView(up, squareParams())
        page.addView(middle, LinearLayout.LayoutParams(-1, dp(64)))
        val down = button("▼")
        page.addView(down, squareParams())
        up.setOnClickListener { key("UP") }
        down.setOnClickListener { key("DOWN") }
        left.setOnClickListener { key("LEFT") }
        right.setOnClickListener { key("RIGHT") }
        ok.setOnClickListener { key("ENTER") }

        val row1 = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.HORIZONTAL
        }
        listOf("BACK", "HOME", "MUTE").forEach { name ->
            val b = button(name)
            b.setOnClickListener {
                when (name) {
                    "BACK" -> key("BACK")
                    "HOME" -> key("HOME")
                    "MUTE" -> command("ssap://audio/setMute", JSONObject().put("mute", true))
                }
            }
            row1.addView(b, LinearLayout.LayoutParams(0, dp(54), 1f).apply {
                setMargins(dp(4), dp(14), dp(4), dp(4))
            })
        }
        page.addView(row1)

        val row2 = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.HORIZONTAL
        }
        listOf("VOL −", "VOL +", "CH −", "CH +").forEach { name ->
            val b = button(name, 14f)
            b.setOnClickListener {
                when (name) {
                    "VOL −" -> command("ssap://audio/volumeDown")
                    "VOL +" -> command("ssap://audio/volumeUp")
                    "CH −" -> command("ssap://tv/channelDown")
                    "CH +" -> command("ssap://tv/channelUp")
                }
            }
            row2.addView(b, LinearLayout.LayoutParams(0, dp(54), 1f).apply {
                setMargins(dp(3), dp(4), dp(3), dp(4))
            })
        }
        page.addView(row2)

        val power = button("POWER OFF")
        power.setBackground(rounded(Color.rgb(150, 43, 62), dp(12)))
        power.setOnClickListener { command("ssap://system/turnOff") }
        page.addView(power, LinearLayout.LayoutParams(-1, dp(56)).apply {
            topMargin = dp(14)
        })

        page.addView(label("Phone and TV must be on the same Wi-Fi network.", 12f, Color.LTGRAY),
            LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setBackgroundColor(Color.rgb(17, 19, 28))
            addView(page, android.view.ViewGroup.LayoutParams(-1, -2))
        }
        window.statusBarColor = Color.rgb(17, 19, 28)
        window.navigationBarColor = Color.BLACK
        setContentView(scroll)
    }

    private fun squareParams() = LinearLayout.LayoutParams(dp(64), dp(58)).apply {
        setMargins(dp(4), dp(3), dp(4), dp(3))
    }

    private fun rounded(color: Int, radius: Int) =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
        }

    private fun button(text: String, size: Float = 16f): Button = Button(this).apply {
        this.text = text
        setTextColor(Color.WHITE)
        textSize = size
        isAllCaps = false
        gravity = Gravity.CENTER
        includeFontPadding = true
        minHeight = 0
        minimumHeight = 0
        minWidth = 0
        minimumWidth = 0
        setPadding(dp(8), dp(8), dp(8), dp(8))
        background = rounded(Color.rgb(77, 62, 125), dp(12))
        stateListAnimator = null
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
