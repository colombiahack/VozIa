package com.vozia.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class MainActivity : Activity() {

    companion object {
        private const val REQ_MUESTRA = 1
        private const val REQ_GUARDAR = 2
        private const val REQ_MIC = 3
        private val IDIOMAS = listOf(
            "es" to "Español", "en" to "Inglés", "pt" to "Portugués", "fr" to "Francés",
            "it" to "Italiano", "de" to "Alemán", "nl" to "Neerlandés", "pl" to "Polaco",
            "tr" to "Turco", "ru" to "Ruso", "ar" to "Árabe", "zh-cn" to "Chino",
            "ja" to "Japonés", "ko" to "Coreano", "hi" to "Hindi"
        )
    }

    private val hilo = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("vozia", MODE_PRIVATE) }

    private lateinit var txtTexto: EditText
    private lateinit var lblContador: TextView
    private lateinit var rbLocal: RadioButton
    private lateinit var rbClon: RadioButton
    private lateinit var seccionLocal: LinearLayout
    private lateinit var seccionClon: LinearLayout
    private lateinit var spMotor: Spinner
    private lateinit var spVoz: Spinner
    private lateinit var spGenero: Spinner
    private lateinit var chkSoloEs: CheckBox
    private lateinit var skVelocidad: SeekBar
    private lateinit var skTono: SeekBar
    private lateinit var txtUrl: EditText
    private lateinit var txtClave: EditText
    private lateinit var lblMuestra: TextView
    private lateinit var btnGrabar: Button
    private lateinit var spIdioma: Spinner
    private lateinit var spFormato: Spinner
    private lateinit var chkPermiso: CheckBox
    private lateinit var btnGenerar: Button
    private lateinit var btnEscuchar: Button
    private lateinit var btnGuardar: Button
    private lateinit var progreso: ProgressBar
    private lateinit var lblEstado: TextView

    private var tts: TextToSpeech? = null
    private var motorActual: String? = null
    private var motores: List<TextToSpeech.EngineInfo> = emptyList()
    private var voces: List<Voice> = emptyList()
    private var muestra: File? = null
    private var grabadora: MediaRecorder? = null
    private var inicioGrabacion = 0L
    private var reproductor: MediaPlayer? = null
    private var resultado: File? = null

    // Enlace automático con Colab
    private lateinit var lblCodigo: TextView
    private val hiloEnlace = Executors.newSingleThreadExecutor()
    private val manejador = Handler(Looper.getMainLooper())
    private var esperaHasta = 0L
    private var conectado = false
    private val codigoEnlace: String by lazy {
        prefs.getString("codigo", null) ?: run {
            val letras = "abcdefghijkmnpqrstuvwxyz23456789"
            val azar = SecureRandom()
            val nuevo = "vozia-" + (1..16).map { letras[azar.nextInt(letras.length)] }.joinToString("")
            prefs.edit().putString("codigo", nuevo).apply()
            nuevo
        }
    }

    // ---------------------------------------------------------------- Interfaz

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(construirInterfaz())
        iniciarMotor(prefs.getString("motor", null))
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun titulo(t: String) = TextView(this).apply {
        text = t; textSize = 17f; setTypeface(null, Typeface.BOLD)
        setPadding(0, dp(18), 0, dp(6))
    }

    private fun nota(t: String) = TextView(this).apply {
        text = t; textSize = 13f; setTextColor(Color.GRAY); setPadding(0, dp(2), 0, dp(6))
    }

    private fun boton(t: String, accion: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; setOnClickListener { accion() }
    }

    private fun lista(items: List<String>) = Spinner(this).apply {
        adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, items)
    }

    private fun deslizador(etiqueta: String, contenedor: LinearLayout): SeekBar {
        val lbl = TextView(this).apply { text = "$etiqueta: 1.0x"; setPadding(0, dp(10), 0, 0) }
        val sk = SeekBar(this).apply {
            max = 15; progress = 5
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                    lbl.text = String.format(Locale.US, "%s: %.1fx", etiqueta, 0.5f + p * 0.1f)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        contenedor.addView(lbl); contenedor.addView(sk)
        return sk
    }

    private fun valor(sk: SeekBar) = 0.5f + sk.progress * 0.1f

    private fun fila(vararg vistas: View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        vistas.forEach { addView(it, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }
    }

    private fun construirInterfaz(): View {
        val contenido = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(16))
        }

        contenido.addView(titulo("1. Escribe el texto"))
        txtTexto = EditText(this).apply {
            hint = "Escribe aquí lo que quieres que diga la voz…"
            minLines = 5; gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setText(prefs.getString("texto", ""))
        }
        lblContador = nota("0 caracteres")
        txtTexto.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { lblContador.text = "${s?.length ?: 0} caracteres" }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        lblContador.text = "${txtTexto.text.length} caracteres"
        contenido.addView(txtTexto); contenido.addView(lblContador)

        contenido.addView(titulo("2. Elige cómo generar la voz"))
        rbLocal = RadioButton(this).apply { text = "Voces del teléfono (gratis, sin internet)"; id = View.generateViewId() }
        rbClon = RadioButton(this).apply { text = "Clonar una voz (servidor gratis en Colab)"; id = View.generateViewId() }
        val grupo = RadioGroup(this).apply { addView(rbLocal); addView(rbClon) }
        contenido.addView(grupo)

        // --- Sección voces del teléfono
        seccionLocal = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        seccionLocal.addView(nota("Motor de voz instalado"))
        spMotor = Spinner(this)
        seccionLocal.addView(spMotor)
        chkSoloEs = CheckBox(this).apply {
            text = "Mostrar solo voces en español"; isChecked = prefs.getBoolean("soloEs", true)
            setOnCheckedChangeListener { _, _ -> cargarVoces() }
        }
        seccionLocal.addView(chkSoloEs)
        seccionLocal.addView(nota("Mostrar voces"))
        spGenero = lista(listOf("Todas", "♀ Solo femeninas", "♂ Solo masculinas"))
        spGenero.setSelection(prefs.getInt("filtroGenero", 0))
        spGenero.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { cargarVoces() }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        seccionLocal.addView(spGenero)
        seccionLocal.addView(nota("Voz  (♀ femenina · ♂ masculina · ❔ sin identificar)"))
        spVoz = Spinner(this)
        seccionLocal.addView(spVoz)
        seccionLocal.addView(fila(
            boton("🔊 Probar") { probarVoz() },
            boton("♀ Es mujer") { marcarGenero("F") },
            boton("♂ Es hombre") { marcarGenero("M") }
        ))
        seccionLocal.addView(nota("¿Sale ❔? Pulsa Probar, escúchala y márcala. La app lo recordará."))
        skTono = deslizador("Tono", seccionLocal)
        seccionLocal.addView(boton("➕ Conseguir más voces") { masVoces() })
        contenido.addView(seccionLocal)

        // --- Sección clonación
        seccionClon = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        seccionClon.addView(titulo("Conexión automática"))
        seccionClon.addView(nota("Solo la primera vez: copia tu código y guárdalo en Colab como secreto (en Colab: ícono 🔑 Secretos → Agregar → Nombre: VOZIA_CODIGO, Valor: tu código → activa \"Acceso al notebook\")."))
        lblCodigo = TextView(this).apply {
            text = codigoEnlace; textSize = 16f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setTextIsSelectable(true); setPadding(0, dp(4), 0, dp(4))
        }
        seccionClon.addView(lblCodigo)
        seccionClon.addView(boton("📋 Copiar mi código") {
            val portapapeles = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            portapapeles.setPrimaryClip(ClipData.newPlainText("VOZIA_CODIGO", codigoEnlace))
            estado("Código copiado. Pégalo en Colab como secreto VOZIA_CODIGO.")
        })
        seccionClon.addView(nota("Cada vez: abre Colab, activa la GPU T4 y pulsa \"Ejecutar todas\". Vuelve a la app: se conectará sola."))
        seccionClon.addView(boton("🚀 Abrir servidor en Google Colab") {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(
                    "https://colab.research.google.com/github/colombiahack/VozIa/blob/main/servidor/VozIA_Colab.ipynb")))
                esperarServidor()
            } catch (e: Exception) { estado("No hay navegador para abrir Colab") }
        })
        seccionClon.addView(boton("🔄 Conectar ahora") { buscarServidor(silencioso = false) })
        seccionClon.addView(nota("Conexión manual (se llena sola si usas el código):"))
        txtUrl = EditText(this).apply {
            hint = "https://xxxx.trycloudflare.com"; setSingleLine()
            inputType = InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_CLASS_TEXT
            setText(prefs.getString("url", ""))
        }
        txtClave = EditText(this).apply {
            hint = "Clave"; setSingleLine(); setText(prefs.getString("clave", ""))
        }
        seccionClon.addView(txtUrl); seccionClon.addView(txtClave)
        seccionClon.addView(boton("🔌 Probar conexión") { probarConexion() })
        seccionClon.addView(titulo("Muestra de la voz (10–30 s, sin ruido)"))
        lblMuestra = nota("Ninguna muestra todavía")
        btnGrabar = boton("🎤 Grabar") { alternarGrabacion() }
        seccionClon.addView(fila(boton("📂 Elegir audio") { elegirMuestra() }, btnGrabar))
        seccionClon.addView(lblMuestra)
        seccionClon.addView(nota("Idioma del texto"))
        spIdioma = lista(IDIOMAS.map { it.second })
        seccionClon.addView(spIdioma)
        seccionClon.addView(nota("Formato de descarga"))
        spFormato = lista(listOf("MP3", "WAV"))
        seccionClon.addView(spFormato)
        chkPermiso = CheckBox(this).apply {
            text = "La voz es mía o tengo permiso de su dueño para clonarla"
            isChecked = prefs.getBoolean("permiso", false)
        }
        seccionClon.addView(chkPermiso)
        contenido.addView(seccionClon)

        skVelocidad = deslizador("Velocidad", contenido)

        val desplazable = ScrollView(this).apply { addView(contenido) }

        // --- Barra inferior fija
        progreso = ProgressBar(this).apply { isIndeterminate = true; visibility = View.GONE }
        lblEstado = TextView(this).apply { textSize = 14f; setPadding(0, dp(4), 0, dp(4)) }
        btnGenerar = boton("✨ Generar voz") { generar() }
        btnEscuchar = boton("▶ Escuchar") { escuchar() }.apply { isEnabled = false }
        btnGuardar = boton("💾 Guardar") { guardar() }.apply { isEnabled = false }
        val barra = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(6), dp(16), dp(10))
            setBackgroundColor(Color.parseColor("#F1F1F4"))
            addView(fila(progreso, lblEstado).apply { gravity = Gravity.CENTER_VERTICAL })
            addView(btnGenerar)
            addView(fila(btnEscuchar, btnGuardar))
        }
        (progreso.layoutParams as LinearLayout.LayoutParams).apply { width = WRAP_CONTENT; weight = 0f }
        (lblEstado.layoutParams as LinearLayout.LayoutParams).apply { width = 0; weight = 1f }

        grupo.setOnCheckedChangeListener { _, _ ->
            mostrarSeccion()
            if (rbClon.isChecked && !conectado) buscarServidor(silencioso = true)
        }
        if (prefs.getBoolean("modoClon", false)) rbClon.isChecked = true else rbLocal.isChecked = true
        IDIOMAS.indexOfFirst { it.first == prefs.getString("idioma", "es") }.takeIf { it >= 0 }?.let { spIdioma.setSelection(it) }
        spFormato.setSelection(prefs.getInt("formato", 0))
        mostrarSeccion()

        // Encabezado propio (reemplaza la barra del sistema)
        val encabezado = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#1F1F24"))
            setPadding(dp(16), dp(14), dp(16), dp(14))
            addView(TextView(this@MainActivity).apply {
                text = "🎙️ VozIA"; textSize = 22f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE)
            })
            addView(TextView(this@MainActivity).apply {
                text = "Generador de voz"; textSize = 13f; setTextColor(Color.parseColor("#B8B8C0"))
            })
        }

        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(encabezado, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(desplazable, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(barra, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        // Android 15+ dibuja la app detrás de la barra de estado, la de navegación y el teclado:
        // dejamos espacio arriba y abajo para que nada quede tapado.
        if (Build.VERSION.SDK_INT >= 35) {
            val rellenoArriba = encabezado.paddingTop
            val rellenoAbajo = barra.paddingBottom
            raiz.setOnApplyWindowInsetsListener { _, insets ->
                val barras = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                val teclado = insets.getInsets(WindowInsets.Type.ime())
                encabezado.setPadding(encabezado.paddingLeft, rellenoArriba + barras.top, encabezado.paddingRight, encabezado.paddingBottom)
                barra.setPadding(barra.paddingLeft, barra.paddingTop, barra.paddingRight,
                    rellenoAbajo + maxOf(barras.bottom, teclado.bottom) + dp(8))
                insets
            }
        }
        return raiz
    }

    private fun mostrarSeccion() {
        seccionLocal.visibility = if (rbLocal.isChecked) View.VISIBLE else View.GONE
        seccionClon.visibility = if (rbClon.isChecked) View.VISIBLE else View.GONE
    }

    private fun estado(t: String) { lblEstado.text = t }

    private fun ocupar(si: Boolean, t: String) {
        progreso.visibility = if (si) View.VISIBLE else View.GONE
        btnGenerar.isEnabled = !si
        estado(t)
    }

    private fun guardarPreferencias() {
        prefs.edit()
            .putString("texto", txtTexto.text.toString())
            .putBoolean("modoClon", rbClon.isChecked)
            .putBoolean("soloEs", chkSoloEs.isChecked)
            .putInt("filtroGenero", spGenero.selectedItemPosition)
            .putString("motor", motorActual)
            .putString("voz", voces.getOrNull(spVoz.selectedItemPosition)?.name)
            .putString("url", txtUrl.text.toString().trim())
            .putString("clave", txtClave.text.toString().trim())
            .putString("idioma", IDIOMAS[spIdioma.selectedItemPosition].first)
            .putInt("formato", spFormato.selectedItemPosition)
            .putBoolean("permiso", chkPermiso.isChecked)
            .apply()
    }

    override fun onPause() {
        super.onPause()
        guardarPreferencias()
    }

    override fun onResume() {
        super.onResume()
        tts?.let { llenarMotores(it) } // por si instaló un motor nuevo
        if (rbClon.isChecked && !conectado) buscarServidor(silencioso = true)
    }

    override fun onDestroy() {
        manejador.removeCallbacksAndMessages(null)
        hiloEnlace.shutdownNow()
        tts?.shutdown()
        reproductor?.release()
        grabadora?.release()
        hilo.shutdownNow()
        super.onDestroy()
    }

    // ------------------------------------------------------ Voces del teléfono

    private fun iniciarMotor(paquete: String?) {
        tts?.shutdown()
        tts = null
        estado("Iniciando motor de voz…")
        var nuevo: TextToSpeech? = null
        nuevo = TextToSpeech(applicationContext, { codigo ->
            runOnUiThread {
                val t = nuevo ?: return@runOnUiThread
                if (codigo == TextToSpeech.SUCCESS) {
                    tts = t
                    motorActual = paquete ?: t.defaultEngine
                    llenarMotores(t)
                    cargarVoces()
                    estado("Listo. Escribe un texto y pulsa Generar.")
                } else {
                    estado("No se pudo iniciar ese motor de voz. Elige otro.")
                    if (paquete != null) iniciarMotor(null)
                }
            }
        }, paquete)
    }

    private fun llenarMotores(t: TextToSpeech) {
        val nuevos = try { t.engines ?: emptyList() } catch (e: Exception) { emptyList() }
        if (nuevos.map { it.name } == motores.map { it.name } && spMotor.adapter != null) return
        motores = nuevos
        spMotor.onItemSelectedListener = null
        spMotor.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            motores.map { it.label ?: it.name })
        motores.indexOfFirst { it.name == motorActual }.takeIf { it >= 0 }?.let { spMotor.setSelection(it, false) }
        spMotor.post {
            spMotor.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    val elegido = motores.getOrNull(pos)?.name ?: return
                    if (elegido != motorActual) {
                        prefs.edit().remove("voz").apply()
                        iniciarMotor(elegido)
                    }
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
    }

    private fun cargarVoces() {
        val t = tts ?: return
        val guardada = voces.getOrNull(spVoz.selectedItemPosition)?.name ?: prefs.getString("voz", null)
        val todas = try { t.voices?.toList() ?: emptyList() } catch (e: Exception) { emptyList() }
        voces = todas
            .filter { !chkSoloEs.isChecked || it.locale.language == "es" }
            .filter { it.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true }
            .filter {
                when (spGenero.selectedItemPosition) {
                    1 -> genero(it) == "F"
                    2 -> genero(it) == "M"
                    else -> true
                }
            }
            .sortedWith(compareBy<Voice>({ it.isNetworkConnectionRequired }, { it.locale.toString() }, { it.name }))
        val nombres = if (voces.isEmpty()) listOf("(voz predeterminada del motor)") else voces.map { v ->
            val simbolo = when (genero(v)) { "F" -> "♀ Mujer"; "M" -> "♂ Hombre"; else -> "❔" }
            simbolo + " · " + v.locale.getDisplayName(Locale.forLanguageTag("es")) + " · " + v.name +
                (if (v.isNetworkConnectionRequired) " (internet)" else "")
        }
        spVoz.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, nombres)
        voces.indexOfFirst { it.name == guardada }.takeIf { it >= 0 }?.let { spVoz.setSelection(it) }
        if (voces.isEmpty() && spGenero.selectedItemPosition != 0) {
            estado("No hay voces marcadas con ese género. Elige \"Todas\", prueba las voces y márcalas.")
        } else if (voces.isEmpty() && chkSoloEs.isChecked) {
            estado("Este motor no tiene voces en español. Desmarca el filtro o consigue más voces.")
        }
    }

    /** "F", "M" o null. Primero lo que marcó el usuario; si no, lo deduce del nombre. */
    private fun genero(v: Voice): String? {
        prefs.getString("genero_" + v.name, null)?.let { return it }
        val n = v.name.lowercase(Locale.ROOT)
        return when {
            Regex("smtf\\d|female|femenin|mujer|woman").containsMatchIn(n) -> "F"
            Regex("smtm\\d|(^|[^e])male|mascul|hombre").containsMatchIn(n) -> "M"
            else -> null
        }
    }

    private fun marcarGenero(g: String) {
        val v = voces.getOrNull(spVoz.selectedItemPosition)
            ?: return estado("Primero elige una voz de la lista")
        prefs.edit().putString("genero_" + v.name, g).apply()
        cargarVoces()
        estado("Voz marcada como " + (if (g == "F") "♀ mujer" else "♂ hombre"))
    }

    private fun probarVoz() {
        val t = tts ?: return estado("El motor de voz aún no está listo")
        detenerReproduccion()
        voces.getOrNull(spVoz.selectedItemPosition)?.let { t.voice = it }
        t.setSpeechRate(valor(skVelocidad))
        t.setPitch(valor(skTono))
        t.speak("Hola, así suena esta voz. ¿Te gusta cómo hablo?", TextToSpeech.QUEUE_FLUSH, null, "prueba")
    }

    private fun masVoces() {
        val opciones = arrayOf(
            "Descargar SherpaTTS (voces neuronales gratis, F-Droid)",
            "Descargar voces de Google en el teléfono",
            "Ajustes de voz del teléfono"
        )
        AlertDialog.Builder(this).setTitle("Conseguir más voces").setItems(opciones) { _, i ->
            val intent = when (i) {
                0 -> Intent(Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/packages/org.woheller69.ttsengine/"))
                1 -> Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply { motorActual?.let { setPackage(it) } }
                else -> Intent("com.android.settings.TTS_SETTINGS")
            }
            try { startActivity(intent) } catch (e: Exception) { estado("No se pudo abrir esa opción en este teléfono") }
        }.show()
    }

    private fun generarLocal(texto: String) {
        val t = tts ?: return estado("El motor de voz aún no está listo")
        val voz = voces.getOrNull(spVoz.selectedItemPosition)
        if (voz != null) t.voice = voz else t.language = Locale.forLanguageTag("es")
        t.setSpeechRate(valor(skVelocidad))
        t.setPitch(valor(skTono))
        val partes = Texto.dividir(texto, minOf(TextToSpeech.getMaxSpeechInputLength(), 2000))
        ocupar(true, "Generando…")
        hilo.execute {
            try {
                val dir = File(cacheDir, "partes").apply { deleteRecursively(); mkdirs() }
                val archivos = partes.mapIndexed { i, p ->
                    runOnUiThread { estado("Generando parte ${i + 1} de ${partes.size}…") }
                    File(dir, "p$i.wav").also { sintetizar(t, p, it) }
                }
                val salida = File(cacheDir, "voz_${System.currentTimeMillis()}.wav")
                Wav.unir(archivos, salida)
                dir.deleteRecursively()
                terminado(salida)
            } catch (e: Exception) {
                fallo(e)
            }
        }
    }

    private fun sintetizar(t: TextToSpeech, texto: String, archivo: File) {
        val fin = CountDownLatch(1)
        var error: String? = null
        val id = "vozia_" + System.nanoTime()
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { if (utteranceId == id) fin.countDown() }
            @Deprecated("Requerido por la API")
            override fun onError(utteranceId: String?) {
                if (utteranceId == id) { error = "El motor de voz falló"; fin.countDown() }
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                if (utteranceId == id) {
                    error = if (errorCode == TextToSpeech.ERROR_NETWORK || errorCode == TextToSpeech.ERROR_NETWORK_TIMEOUT)
                        "Esta voz necesita internet" else "El motor de voz falló (código $errorCode)"
                    fin.countDown()
                }
            }
        })
        if (t.synthesizeToFile(texto, Bundle(), archivo, id) != TextToSpeech.SUCCESS) {
            throw Exception("El motor rechazó el texto")
        }
        if (!fin.await(180, TimeUnit.SECONDS)) throw Exception("El motor tardó demasiado")
        error?.let { throw Exception(it) }
        if (!archivo.exists() || archivo.length() < 100) {
            throw Exception("Este motor no permite guardar audio. Prueba otra voz o motor.")
        }
    }

    // ------------------------------------------------------------ Clonación

    private fun probarConexion() {
        val url = txtUrl.text.toString().trim()
        if (url.isEmpty()) return estado("Pega primero la URL del servidor")
        ocupar(true, "Conectando…")
        hilo.execute {
            try {
                val r = ClonCliente.estado(url)
                runOnUiThread { ocupar(false, r) }
            } catch (e: Exception) {
                fallo(e)
            }
        }
    }

    /** Busca la URL y la clave que publicó Colab con nuestro código y las prueba. */
    private fun buscarServidor(silencioso: Boolean) {
        if (!silencioso) ocupar(true, "Buscando tu servidor de Colab…")
        hiloEnlace.execute {
            try {
                val s = ClonCliente.buscarServidor(codigoEnlace)
                if (s == null) {
                    if (!silencioso) runOnUiThread {
                        ocupar(false, "Aún no aparece tu servidor. Ejecuta Colab (con el secreto VOZIA_CODIGO) y espera a que diga LISTO.")
                    }
                    return@execute
                }
                val r = ClonCliente.estado(s.url)
                runOnUiThread {
                    txtUrl.setText(s.url)
                    txtClave.setText(s.clave)
                    conectado = true
                    esperaHasta = 0L
                    guardarPreferencias()
                    ocupar(false, r)
                }
            } catch (e: Exception) {
                if (!silencioso) runOnUiThread {
                    ocupar(false, "El último servidor ya no responde. Abre Colab y pulsa \"Ejecutar todas\".")
                }
            }
        }
    }

    /** Tras abrir Colab, revisa cada 15 s durante 15 min si el servidor ya está listo. */
    private fun esperarServidor() {
        conectado = false
        esperaHasta = System.currentTimeMillis() + 15 * 60_000
        manejador.removeCallbacksAndMessages(null)
        val revisar = object : Runnable {
            override fun run() {
                if (conectado || System.currentTimeMillis() > esperaHasta) return
                buscarServidor(silencioso = true)
                manejador.postDelayed(this, 15_000)
            }
        }
        manejador.postDelayed(revisar, 15_000)
    }

    private fun elegirMuestra() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*")
        startActivityForResult(i, REQ_MUESTRA)
    }

    private fun alternarGrabacion() {
        if (grabadora != null) { detenerGrabacion(); return }
        if (Build.VERSION.SDK_INT >= 23 &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
            return
        }
        val archivo = File(cacheDir, "muestra_grabada.m4a").apply { delete() }
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44100)
            r.setAudioEncodingBitRate(128000)
            r.setAudioChannels(1)
            r.setOutputFile(archivo.absolutePath)
            r.prepare()
            r.start()
        } catch (e: Exception) {
            r.release()
            return estado("No se pudo usar el micrófono: ${e.message}")
        }
        grabadora = r
        inicioGrabacion = System.currentTimeMillis()
        btnGrabar.text = "⏹ Detener"
        estado("🔴 Grabando… habla claro y natural durante 10–30 segundos")
    }

    private fun detenerGrabacion() {
        val r = grabadora ?: return
        grabadora = null
        try { r.stop() } catch (e: RuntimeException) { /* grabación demasiado corta */ }
        r.release()
        btnGrabar.text = "🎤 Grabar"
        val segundos = (System.currentTimeMillis() - inicioGrabacion) / 1000
        val archivo = File(cacheDir, "muestra_grabada.m4a")
        if (archivo.length() > 2000 && segundos >= 3) {
            muestra = archivo
            lblMuestra.text = "✓ Muestra: grabación de $segundos s"
            estado(if (segundos < 8) "Muestra lista (más de 10 s da mejor resultado)" else "Muestra lista")
        } else {
            estado("Grabación muy corta. Intenta de nuevo (mínimo 3 s).")
        }
    }

    override fun onRequestPermissionsResult(code: Int, permisos: Array<out String>, resultados: IntArray) {
        super.onRequestPermissionsResult(code, permisos, resultados)
        if (code == REQ_MIC) {
            if (resultados.firstOrNull() == PackageManager.PERMISSION_GRANTED) alternarGrabacion()
            else estado("Sin permiso de micrófono no se puede grabar")
        }
    }

    private fun generarClon(texto: String) {
        val url = txtUrl.text.toString().trim()
        if (url.isEmpty()) return estado("Pega la URL del servidor (la muestra Colab)")
        val m = muestra ?: return estado("Elige o graba una muestra de voz primero")
        if (!chkPermiso.isChecked) return estado("Confirma que tienes permiso para usar esa voz")
        val clave = txtClave.text.toString()
        val idioma = IDIOMAS[spIdioma.selectedItemPosition].first
        val formato = if (spFormato.selectedItemPosition == 0) "mp3" else "wav"
        val velocidad = valor(skVelocidad)
        ocupar(true, "Clonando voz en el servidor… (10 s a 2 min)")
        hilo.execute {
            try {
                val salida = File(cacheDir, "voz_${System.currentTimeMillis()}.$formato")
                ClonCliente.clonar(url, clave, texto, idioma, formato, velocidad, m, salida)
                terminado(salida)
            } catch (e: Exception) {
                fallo(e)
            }
        }
    }

    // ------------------------------------------------------------ Acciones

    private fun generar() {
        val texto = txtTexto.text.toString().trim()
        if (texto.isEmpty()) return estado("Escribe un texto primero")
        if (grabadora != null) detenerGrabacion()
        detenerReproduccion()
        guardarPreferencias()
        if (rbClon.isChecked) generarClon(texto) else generarLocal(texto)
    }

    private fun terminado(archivo: File) = runOnUiThread {
        resultado?.takeIf { it != archivo }?.delete()
        resultado = archivo
        btnEscuchar.isEnabled = true
        btnGuardar.isEnabled = true
        ocupar(false, "✅ Audio listo (${archivo.length() / 1024} KB). Escúchalo o guárdalo.")
        escuchar()
    }

    private fun fallo(e: Exception) = runOnUiThread {
        val msg = when (e) {
            is UnknownHostException -> "No se encontró el servidor. Revisa la URL y tu internet."
            is SocketTimeoutException -> "El servidor tardó demasiado en responder."
            else -> e.message ?: e.toString()
        }
        ocupar(false, "❌ $msg")
    }

    private fun detenerReproduccion() {
        reproductor?.let { try { it.stop() } catch (_: Exception) {}; it.release() }
        reproductor = null
        btnEscuchar.text = "▶ Escuchar"
    }

    private fun escuchar() {
        val archivo = resultado ?: return
        if (reproductor != null) { detenerReproduccion(); return }
        try {
            val mp = MediaPlayer()
            mp.setDataSource(archivo.absolutePath)
            mp.setOnCompletionListener { detenerReproduccion() }
            mp.prepare()
            mp.start()
            reproductor = mp
            btnEscuchar.text = "⏹ Detener"
        } catch (e: Exception) {
            estado("No se pudo reproducir: ${e.message}")
        }
    }

    private fun guardar() {
        val archivo = resultado ?: return
        val ext = archivo.extension
        val fecha = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(if (ext == "mp3") "audio/mpeg" else "audio/x-wav")
            .putExtra(Intent.EXTRA_TITLE, "VozIA_$fecha.$ext")
        startActivityForResult(i, REQ_GUARDAR)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        try {
            when (requestCode) {
                REQ_MUESTRA -> {
                    val destino = File(cacheDir, "muestra_elegida")
                    contentResolver.openInputStream(uri)?.use { e -> destino.outputStream().use { e.copyTo(it) } }
                    muestra = destino
                    lblMuestra.text = "✓ Muestra: archivo elegido (${destino.length() / 1024} KB)"
                    estado("Muestra lista")
                }
                REQ_GUARDAR -> {
                    val archivo = resultado ?: return
                    contentResolver.openOutputStream(uri)?.use { s -> archivo.inputStream().use { it.copyTo(s) } }
                    estado("💾 Guardado correctamente")
                }
            }
        } catch (e: Exception) {
            estado("❌ No se pudo copiar el archivo: ${e.message}")
        }
    }
}
