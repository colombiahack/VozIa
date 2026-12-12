package com.vozia.app

import java.io.ByteArrayOutputStream
import java.io.File

/** Divide textos largos en partes que el motor de voz acepte, respetando oraciones. */
object Texto {
    fun dividir(texto: String, max: Int): List<String> {
        val oraciones = Regex("(?<=[.!?;:\\n])\\s+").split(texto.trim())
        val partes = mutableListOf<String>()
        val actual = StringBuilder()
        for (oracion in oraciones) {
            var resto = oracion.trim()
            while (resto.length > max) {
                if (actual.isNotEmpty()) { partes.add(actual.toString()); actual.clear() }
                val corte = resto.lastIndexOf(' ', max).let { if (it <= 0) max else it }
                partes.add(resto.substring(0, corte))
                resto = resto.substring(corte).trim()
            }
            if (resto.isEmpty()) continue
            if (actual.isNotEmpty() && actual.length + resto.length + 1 > max) {
                partes.add(actual.toString()); actual.clear()
            }
            if (actual.isNotEmpty()) actual.append(' ')
            actual.append(resto)
        }
        if (actual.isNotBlank()) partes.add(actual.toString())
        return partes.filter { it.isNotBlank() }
    }
}

/** Une varios archivos WAV PCM (mismo formato) en uno solo. */
object Wav {
    private class Partes(val fmt: ByteArray, val datos: ByteArray)

    private fun le32(b: ByteArray, i: Int): Int =
        (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8) or
            ((b[i + 2].toInt() and 0xFF) shl 16) or ((b[i + 3].toInt() and 0xFF) shl 24)

    private fun leer(f: File): Partes {
        val b = f.readBytes()
        if (b.size < 12 || String(b, 0, 4, Charsets.US_ASCII) != "RIFF" ||
            String(b, 8, 4, Charsets.US_ASCII) != "WAVE"
        ) throw Exception("El motor no generó un WAV válido")
        var i = 12
        var fmt: ByteArray? = null
        var datos: ByteArray? = null
        while (i + 8 <= b.size) {
            val id = String(b, i, 4, Charsets.US_ASCII)
            val inicio = i + 8
            var tam = le32(b, i + 4)
            // Algunos motores escriben tamaños 0 o -1 en el bloque de datos
            if (tam < 0 || inicio + tam > b.size || (id == "data" && tam == 0)) tam = b.size - inicio
            when (id) {
                "fmt " -> fmt = b.copyOfRange(inicio, inicio + tam)
                "data" -> datos = b.copyOfRange(inicio, inicio + tam)
            }
            i = inicio + tam + (tam and 1)
        }
        return Partes(fmt ?: throw Exception("WAV sin formato"), datos ?: ByteArray(0))
    }

    fun unir(archivos: List<File>, destino: File) {
        if (archivos.size == 1) { archivos[0].copyTo(destino, overwrite = true); return }
        val partes = archivos.map { leer(it) }
        val fmt = partes[0].fmt
        val total = partes.sumOf { it.datos.size }
        val out = ByteArrayOutputStream()
        fun texto(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))
        fun entero(v: Int) { for (k in 0 until 4) out.write((v shr (8 * k)) and 0xFF) }
        texto("RIFF"); entero(4 + (8 + fmt.size) + (8 + total)); texto("WAVE")
        texto("fmt "); entero(fmt.size); out.write(fmt)
        texto("data"); entero(total)
        partes.forEach { out.write(it.datos) }
        destino.writeBytes(out.toByteArray())
    }
}
