package com.vozia.app

import org.json.JSONObject
import java.io.DataOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Habla con el servidor de clonación (servidor/app.py). */
object ClonCliente {

    fun normalizar(url: String): String {
        var u = url.trim().trimEnd('/')
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://$u"
        return u
    }

    fun estado(url: String): String {
        val c = URL(normalizar(url) + "/").openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        try {
            val codigo = c.responseCode
            val cuerpo = leer(c, codigo)
            if (codigo != 200) throw Exception("El servidor respondió con error $codigo")
            val j = JSONObject(cuerpo)
            return if (j.optBoolean("listo")) "Conectado ✓ Modelo listo para clonar"
            else "Conectado ✓ El modelo aún está cargando, espera un minuto"
        } finally {
            c.disconnect()
        }
    }

    fun clonar(
        url: String, clave: String, texto: String, idioma: String, formato: String,
        velocidad: Float, muestra: File, destino: File
    ) {
        val limite = "----VozIA" + System.currentTimeMillis()
        val c = URL(normalizar(url) + "/clonar").openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 20_000
        c.readTimeout = 10 * 60_000
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$limite")
        if (clave.isNotBlank()) c.setRequestProperty("X-Clave", clave.trim())
        try {
            DataOutputStream(c.outputStream).use { out ->
                fun campo(nombre: String, valor: String) {
                    out.write("--$limite\r\nContent-Disposition: form-data; name=\"$nombre\"\r\n\r\n".toByteArray())
                    out.write(valor.toByteArray(Charsets.UTF_8))
                    out.write("\r\n".toByteArray())
                }
                campo("texto", texto)
                campo("idioma", idioma)
                campo("formato", formato)
                campo("velocidad", velocidad.toString())
                out.write(
                    ("--$limite\r\nContent-Disposition: form-data; name=\"archivo\"; " +
                        "filename=\"${muestra.name}\"\r\nContent-Type: application/octet-stream\r\n\r\n").toByteArray()
                )
                muestra.inputStream().use { it.copyTo(out) }
                out.write("\r\n--$limite--\r\n".toByteArray())
            }
            val codigo = c.responseCode
            if (codigo != 200) {
                val cuerpo = leer(c, codigo)
                val detalle = try { JSONObject(cuerpo).optString("detail", cuerpo) } catch (e: Exception) { cuerpo.take(200) }
                throw Exception(
                    when (codigo) {
                        401 -> "Clave incorrecta"
                        404 -> "URL incorrecta o el servidor está apagado"
                        502, 503, 530 -> "El servidor no responde. ¿Sigue abierto Colab?"
                        else -> "Error $codigo: $detalle"
                    }
                )
            }
            c.inputStream.use { entrada -> destino.outputStream().use { entrada.copyTo(it) } }
        } finally {
            c.disconnect()
        }
    }

    class Servidor(val url: String, val clave: String)

    /**
     * Lee el último mensaje que el notebook de Colab publicó en ntfy.sh con nuestro código.
     * Devuelve null si no hay ninguno en las últimas 12 horas.
     */
    fun buscarServidor(codigo: String, base: String = "https://ntfy.sh"): Servidor? {
        val c = URL("$base/$codigo/json?poll=1&since=12h").openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        try {
            if (c.responseCode != 200) throw Exception("No se pudo consultar la conexión automática (${c.responseCode})")
            var ultimo: Servidor? = null
            c.inputStream.bufferedReader().useLines { lineas ->
                lineas.forEach { linea ->
                    if (linea.isBlank()) return@forEach
                    val evento = try { JSONObject(linea) } catch (e: Exception) { return@forEach }
                    if (evento.optString("event") != "message") return@forEach
                    val datos = try { JSONObject(evento.optString("message")) } catch (e: Exception) { return@forEach }
                    val url = datos.optString("url")
                    if (url.startsWith("http")) ultimo = Servidor(url, datos.optString("clave"))
                }
            }
            return ultimo
        } finally {
            c.disconnect()
        }
    }

    private fun leer(c: HttpURLConnection, codigo: Int): String {
        val s = (if (codigo >= 400) c.errorStream else c.inputStream) ?: return ""
        return s.bufferedReader().use { it.readText() }
    }
}
