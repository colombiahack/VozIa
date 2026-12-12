"""
Servidor de clonación de voz para la app VozIA.

Usa XTTS-v2 (Coqui) para hablar con la voz de una muestra de audio.
Endpoints:
  GET  /         -> estado del servidor
  POST /clonar   -> devuelve el audio generado (WAV o MP3)

Variables de entorno:
  CLAVE          clave que la app debe enviar en la cabecera X-Clave (opcional pero recomendada)
  VOZ_SIMULADA=1 no carga el modelo; genera un tono (solo para pruebas)
"""
import os
import shutil
import subprocess
import tempfile
import threading

from fastapi import FastAPI, File, Form, Header, HTTPException, UploadFile
from fastapi.responses import FileResponse
from starlette.background import BackgroundTask

os.environ.setdefault("COQUI_TOS_AGREED", "1")

IDIOMAS = ["es", "en", "pt", "fr", "it", "de", "pl", "tr", "ru", "nl",
           "cs", "ar", "zh-cn", "ja", "hu", "ko", "hi"]
MAX_CARACTERES = 5000
CLAVE = os.environ.get("CLAVE", "").strip()
SIMULADA = os.environ.get("VOZ_SIMULADA") == "1"

app = FastAPI(title="VozIA - servidor de clonación")
_bloqueo = threading.Lock()
_carga = threading.Lock()
_modelo = None


def modelo():
    """Carga XTTS-v2 la primera vez (tarda 1-2 min y descarga ~1.8 GB)."""
    global _modelo
    with _carga:
        if _modelo is None and not SIMULADA:
            import torch
            from TTS.api import TTS
            dispositivo = "cuda" if torch.cuda.is_available() else "cpu"
            _modelo = TTS("tts_models/multilingual/multi-dataset/xtts_v2").to(dispositivo)
    return _modelo


def ffmpeg(*args):
    r = subprocess.run(["ffmpeg", "-y", "-loglevel", "error", *args],
                       capture_output=True, text=True)
    if r.returncode != 0:
        raise HTTPException(400, f"No se pudo procesar el audio: {r.stderr.strip()[:300]}")


@app.on_event("startup")
def precargar():
    threading.Thread(target=modelo, daemon=True).start()


@app.get("/")
def estado():
    return {
        "ok": True,
        "modelo": "simulado" if SIMULADA else "xtts_v2",
        "listo": SIMULADA or _modelo is not None,
        "idiomas": IDIOMAS,
        "requiere_clave": bool(CLAVE),
    }


@app.post("/clonar")
def clonar(
    texto: str = Form(...),
    archivo: UploadFile = File(...),
    idioma: str = Form("es"),
    formato: str = Form("mp3"),
    velocidad: float = Form(1.0),
    x_clave: str = Header(default=""),
):
    if CLAVE and x_clave != CLAVE:
        raise HTTPException(401, "Clave incorrecta")
    texto = texto.strip()
    if not texto:
        raise HTTPException(400, "El texto está vacío")
    if len(texto) > MAX_CARACTERES:
        raise HTTPException(400, f"Máximo {MAX_CARACTERES} caracteres por petición")
    if idioma not in IDIOMAS:
        raise HTTPException(400, f"Idioma no soportado. Usa uno de: {', '.join(IDIOMAS)}")
    formato = formato.lower()
    if formato not in ("mp3", "wav"):
        raise HTTPException(400, "Formato debe ser mp3 o wav")
    velocidad = min(max(velocidad, 0.5), 2.0)

    carpeta = tempfile.mkdtemp(prefix="vozia_")
    try:
        original = os.path.join(carpeta, "muestra_original")
        with open(original, "wb") as f:
            shutil.copyfileobj(archivo.file, f)
        # Normaliza la muestra: mono, 22.05 kHz, máximo 30 s
        muestra = os.path.join(carpeta, "muestra.wav")
        ffmpeg("-i", original, "-ac", "1", "-ar", "22050", "-t", "30", muestra)

        salida_wav = os.path.join(carpeta, "salida.wav")
        if SIMULADA:
            ffmpeg("-f", "lavfi", "-i", "sine=frequency=440:duration=1", salida_wav)
        else:
            m = modelo()
            with _bloqueo:
                m.tts_to_file(text=texto, speaker_wav=muestra, language=idioma,
                              file_path=salida_wav, speed=velocidad)

        if formato == "mp3":
            final = os.path.join(carpeta, "voz.mp3")
            ffmpeg("-i", salida_wav, "-codec:a", "libmp3lame", "-b:a", "192k", final)
            tipo = "audio/mpeg"
        else:
            final, tipo = salida_wav, "audio/wav"
    except Exception:
        shutil.rmtree(carpeta, ignore_errors=True)
        raise

    return FileResponse(final, media_type=tipo, filename=os.path.basename(final),
                        background=BackgroundTask(shutil.rmtree, carpeta, ignore_errors=True))
