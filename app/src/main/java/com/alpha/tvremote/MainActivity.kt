package com.alpha.tvremote

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.os.Handler
import android.os.Looper
import android.widget.*
import android.graphics.Color
import okhttp3.*
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import android.net.wifi.WifiManager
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
    private var devicesContainer: LinearLayout? = null
    private var requestId = 0
    private var imeFieldFocused = false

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

        val scan = button("SEARCH FOR LG TV")
        page.addView(scan, LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(22) })
        status = label("Searching for TVs on your Wi-Fi…", 14f, Color.rgb(190, 195, 210))
        page.addView(status, LinearLayout.LayoutParams(-1, dp(42)))
        devicesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(8))
        }
        page.addView(devicesContainer, LinearLayout.LayoutParams(-1, -2))
        scan.setOnClickListener { discoverTvs() }

        page.addView(label("QUICK LAUNCH", 13f, Color.rgb(185, 170, 255)),
            LinearLayout.LayoutParams(-1, dp(36)).apply { topMargin = dp(8) })
        val quickLaunch = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val youtube = button("▶  YouTube", 15f)
        youtube.setOnClickListener { launchYouTube() }
        quickLaunch.addView(youtube, LinearLayout.LayoutParams(0, dp(54), 1f).apply {
            setMargins(dp(4), dp(3), dp(4), dp(3))
        })
        val hdmi = button("HDMI", 15f)
        hdmi.setOnClickListener { openHdmiInput() }
        quickLaunch.addView(hdmi, LinearLayout.LayoutParams(0, dp(54), 1f).apply {
            setMargins(dp(4), dp(3), dp(4), dp(3))
        })
        page.addView(quickLaunch)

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
        attachRepeatControl(up, "UP")
        attachRepeatControl(down, "DOWN")
        attachRepeatControl(left, "LEFT")
        attachRepeatControl(right, "RIGHT")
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

        page.addView(label("NUMBER PAD", 13f, Color.rgb(185, 170, 255)),
            LinearLayout.LayoutParams(-1, dp(36)).apply { topMargin = dp(12) })
        for (digits in listOf(listOf("1","2","3"), listOf("4","5","6"), listOf("7","8","9"), listOf("−","0","⌫"))) {
            val digitRow = LinearLayout(this).apply { gravity = Gravity.CENTER }
            digits.forEach { digit ->
                val b = button(digit, 19f)
                b.setOnClickListener {
                    when (digit) {
                        "−" -> key("DASH")
                        "⌫" -> pointerText("BACKSPACE")
                        else -> key(digit)
                    }
                }
                digitRow.addView(b, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    setMargins(dp(4), dp(3), dp(4), dp(3))
                })
            }
            page.addView(digitRow)
        }

        page.addView(label("TEXT INPUT", 13f, Color.rgb(185, 170, 255)),
            LinearLayout.LayoutParams(-1, dp(36)).apply { topMargin = dp(12) })
        val textEntry = EditText(this).apply {
            hint = "Type text to send to your TV"
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            textSize = 16f
            setSingleLine(true)
            setPadding(dp(14), 0, dp(14), 0)
            setBackground(rounded(Color.rgb(39, 42, 55), dp(10)))
        }
        page.addView(textEntry, LinearLayout.LayoutParams(-1, dp(52)))
        val sendText = button("SEND TEXT")
        sendText.setOnClickListener {
            val value = textEntry.text.toString()
            if (value.isNotEmpty()) {
                value.forEach { ch -> pointerText(ch.toString()) }
                textEntry.text.clear()
            }
        }
        page.addView(sendText, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) })

        page.addView(label("ALPHABET KEYS", 13f, Color.rgb(185, 170, 255)),
            LinearLayout.LayoutParams(-1, dp(36)).apply { topMargin = dp(12) })
        for (letters in listOf("QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM")) {
            val letterRow = LinearLayout(this).apply { gravity = Gravity.CENTER }
            letters.forEach { letter ->
                val b = button(letter.toString(), 13f)
                b.setOnClickListener { pointerText(letter.toString()) }
                letterRow.addView(b, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                    setMargins(dp(1), dp(2), dp(1), dp(2))
                })
            }
            page.addView(letterRow)
        }
        val space = button("SPACE")
        space.setOnClickListener { pointerText(" ") }
        page.addView(space, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(4) })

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
        discoverTvs()
    }

    // Send once on touch-down, then repeat after a short hold delay.
    // Releasing or cancelling the touch stops repeats immediately.
    private fun attachRepeatControl(view: Button, keyName: String) {
        val handler = Handler(Looper.getMainLooper())
        var holding = false
        val repeat = object : Runnable {
            override fun run() {
                if (!holding) return
                key(keyName)
                handler.postDelayed(this, 120L)
            }
        }

        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    holding = true
                    key(keyName)
                    handler.postDelayed(repeat, 400L)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    holding = false
                    handler.removeCallbacks(repeat)
                    true
                }
                else -> true
            }
        }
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

    private fun discoverTvs() {
        say("Searching for LG TVs on your Wi-Fi…")
        devicesContainer?.removeAllViews()
        Thread {
            val found = linkedMapOf<String, String>()
            val wifi = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
            val lock = wifi.createMulticastLock("alpha-tv-ssdp").apply { setReferenceCounted(true) }
            try {
                lock.acquire()
                DatagramSocket().use { udp ->
                    udp.soTimeout = 400
                    val group = InetAddress.getByName("239.255.255.250")
                    val targets = listOf(
                        "urn:lge-com:service:webos-second-screen:1",
                        "urn:schemas-upnp-org:device:MediaRenderer:1"
                    )
                    for (target in targets) {
                        val message = ("M-SEARCH * HTTP/1.1\r\n" +
                            "HOST: 239.255.255.250:1900\r\n" +
                            "MAN: \"ssdp:discover\"\r\n" +
                            "MX: 2\r\n" +
                            "ST: $target\r\n\r\n").toByteArray(Charsets.UTF_8)
                        udp.send(DatagramPacket(message, message.size, group, 1900))
                    }
                    val endAt = System.currentTimeMillis() + 4500
                    while (System.currentTimeMillis() < endAt) {
                        try {
                            val buffer = ByteArray(4096)
                            val packet = DatagramPacket(buffer, buffer.size)
                            udp.receive(packet)
                            val response = String(packet.data, 0, packet.length, Charsets.UTF_8)
                            val isLg = response.contains("webos-second-screen", true) ||
                                (response.contains("MediaRenderer", true) &&
                                 (response.contains("LG", true) || response.contains("lge", true)))
                            if (response.startsWith("HTTP/1.1 200", true) && isLg) {
                                val ip = packet.address.hostAddress
                                if (!ip.isNullOrBlank()) found[ip] = "LG webOS TV"
                            }
                        } catch (_: java.net.SocketTimeoutException) {
                        }
                    }
                }
            } catch (_: Exception) {
                runOnUiThread { say("Network scan failed. Check Wi-Fi and try again.") }
            } finally {
                if (lock.isHeld) lock.release()
            }
            runOnUiThread {
                devicesContainer?.removeAllViews()
                if (found.isEmpty()) {
                    say("No LG TV found. Check same Wi-Fi and tap search again.")
                } else {
                    say("Found ${found.size} LG TV(s). Tap your TV to connect.")
                    found.forEach { (ip, name) ->
                        val device = button("$name\n$ip", 15f)
                        device.setBackground(rounded(Color.rgb(48, 55, 75), dp(12)))
                        device.setOnClickListener {
                            tvIp = ip
                            prefs.edit().putString("tv_ip", ip).apply()
                            connectToTv()
                        }
                        devicesContainer?.addView(device, LinearLayout.LayoutParams(-1, dp(64)).apply {
                            setMargins(0, dp(4), 0, dp(4))
                        })
                    }
                }
            }
        }.start()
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
                            "CONTROL_POWER", "CONTROL_MOUSE_AND_KEYBOARD", "CONTROL_INPUT_TEXT", "READ_TV_CHANNEL_LIST", "READ_CURRENT_CHANNEL"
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
                        registerRemoteKeyboard()
                    } else if (msg.optString("id") == "ime_register" ||
                               msg.optJSONObject("payload")?.has("currentWidget") == true) {
                        val widget = msg.optJSONObject("payload")?.optJSONObject("currentWidget")
                        if (widget != null) {
                            imeFieldFocused = widget.optBoolean("focus", false)
                            if (imeFieldFocused) say("Text field ready • alphabet keys enabled")
                            else say("Connected • open a TV search/text field before typing")
                        }
                    } else if (msg.optString("id") == "external_inputs") {
                        val devices = msg.optJSONObject("payload")?.optJSONArray("devices")
                        var selectedId: String? = null
                        if (devices != null) {
                            for (i in 0 until devices.length()) {
                                val device = devices.optJSONObject(i) ?: continue
                                val label = device.optString("label", "")
                                val id = device.optString("id", "")
                                val appId = device.optString("appId", "")
                                val isHdmi = label.contains("HDMI", true) ||
                                    id.contains("hdmi", true) || appId.contains("hdmi", true)
                                val connected = device.optBoolean("connected", false)
                                if (isHdmi && connected) {
                                    selectedId = if (id.isNotBlank()) id else appId
                                    break
                                }
                                if (isHdmi && selectedId == null) {
                                    selectedId = if (id.isNotBlank()) id else appId
                                }
                            }
                        }
                        if (!selectedId.isNullOrBlank()) {
                            command("ssap://tv/switchInput", JSONObject().put("inputId", selectedId))
                            say("Switching to $selectedId…")
                        } else {
                            say("No HDMI input found. Check the set-top box and HDMI cable.")
                        }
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

    private fun launchYouTube() {
        if (socket == null) {
            say("Connect to the LG TV first")
            return
        }
        say("Opening YouTube…")
        command("ssap://system.launcher/launch",
            JSONObject().put("id", "youtube.leanback.v4"))
    }

    private fun openHdmiInput() {
        if (socket == null) {
            say("Connect to the LG TV first")
            return
        }
        say("Finding connected HDMI inputs…")
        socket?.send(JSONObject().put("type", "request")
            .put("id", "external_inputs")
            .put("uri", "ssap://tv/getExternalInputList").toString())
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

    // Subscribe to LG's IME service to detect the active TV text field.
    private fun registerRemoteKeyboard() {
        val payload = JSONObject().put("subscribe", true)
        socket?.send(JSONObject().put("type", "request").put("id", "ime_register")
            .put("uri", "ssap://com.webos.service.ime/registerRemoteKeyboard")
            .put("payload", payload).toString())
    }

    private fun pointerText(value: String) {
        if (socket == null) {
            say("Connect to the TV first")
            return
        }
        // Do not gate typing on the keyboard-focus subscription: some webOS
        // versions do not report currentWidget consistently. The TV accepts
        // insertText when a compatible text field is active.
        command("ssap://com.webos.service.ime/insertText",
            JSONObject().put("text", value).put("replace", false))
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
