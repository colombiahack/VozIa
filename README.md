# 🎙️ VozIA — generador de voz para Android (gratis)

App Android para convertir texto en voz, con dos modos:

| Modo | Cómo funciona | Internet | Costo |
|---|---|---|---|
| **Voces del teléfono** | Usa cualquier motor de voz instalado (Google, Samsung, **SherpaTTS** con voces neuronales). Textos largos sin límite. Guarda en **WAV**. | No | Gratis |
| **Clonar una voz** | Envías una muestra de 10–30 s y el texto a un servidor con **XTTS‑v2** que corre en Google Colab. Guarda en **MP3 o WAV**. 15+ idiomas. | Sí | Gratis (GPU de Colab) |

---

## 1. Obtener el APK con GitHub (sin instalar nada en tu PC)

1. Crea una cuenta en github.com y un repositorio nuevo (por ejemplo `VozIA`).
2. Sube **todo el contenido de esta carpeta** (incluida la carpeta oculta `.github`).
   - Desde la web: *Add file → Upload files* y arrastra las carpetas.
   - O con git: `git init && git add . && git commit -m "VozIA" && git branch -M main && git remote add origin https://github.com/TU_USUARIO/VozIA.git && git push -u origin main`
3. Ve a la pestaña **Actions**: se ejecuta *Compilar APK* solo (tarda ~5 min).
4. Cuando termine, entra a **Releases → "VozIA - última versión"** desde tu celular y descarga `VozIA.apk`.
5. Instálalo (Android te pedirá permitir "instalar apps de origen desconocido").

Cada vez que cambies algo y hagas push, se genera un APK nuevo en el mismo Release.

> Si la web no deja subir la carpeta `.github`, crea el archivo a mano: *Add file → Create new file*, nombre `.github/workflows/compilar-apk.yml`, y pega su contenido.

## 2. Mejores voces sin internet (recomendado)

Instala **SherpaTTS** desde F-Droid (botón *➕ Conseguir más voces* en la app). Dentro de SherpaTTS descarga una voz en español (Piper, p. ej. `es_MX` o `es_ES`). Luego en VozIA elígelo en *Motor de voz instalado*.

## 3. Activar la clonación de voz

1. Abre `servidor/VozIA_Colab.ipynb` en [Google Colab](https://colab.research.google.com) (*Archivo → Subir notebook*).
2. *Entorno de ejecución → Cambiar tipo de entorno → **GPU T4***.
3. *Entorno de ejecución → **Ejecutar todas***. La primera vez tarda 3–5 min.
4. **Conexión automática (recomendado, se configura una sola vez):** en la app toca *📋 Copiar mi código*. En Colab abre el ícono 🔑 **Secretos** (barra izquierda) → *Agregar secreto nuevo* → Nombre `VOZIA_CODIGO`, Valor: tu código → activa *Acceso al notebook*. Desde entonces, al ejecutar Colab la app recibe sola la URL y la clave (vía ntfy.sh).
   Sin código: copia la **URL** (`https://….trycloudflare.com`) y la **clave** que aparecen al final y pégalas en la app.
5. En la app: *Probar conexión* → elige o graba una muestra → escribe el texto → *Generar voz*.

Consejos para una buena clonación: 10–30 segundos, una sola persona, sin música ni ruido, hablando natural.

Límites de Colab gratis: la sesión se cierra tras ~90 min sin uso o ~12 h máximo, y la URL cambia cada vez que lo reinicias.

### Correr el servidor en tu propia PC (opcional, con GPU NVIDIA)

```bash
cd servidor
pip install -r requirements.txt
CLAVE=mi_clave uvicorn app:app --host 0.0.0.0 --port 8000
```
En la app usa `http://IP_DE_TU_PC:8000` (misma red Wi‑Fi). Necesitas `ffmpeg` instalado.

## Uso responsable

Clona solo tu voz o la de personas que te dieron permiso. XTTS‑v2 se distribuye bajo la *Coqui Public Model License*, que permite uso **no comercial**; para un producto comercial cambia el modelo del servidor (por ejemplo F5‑TTS) y revisa su licencia.

## Estructura

```
app/src/main/java/com/vozia/app/
  MainActivity.kt   interfaz, voces del teléfono, grabación, reproducir/guardar
  ClonCliente.kt    conexión con el servidor de clonación
  Utilidades.kt     división de texto largo y unión de WAV
servidor/
  app.py            API FastAPI con XTTS-v2 (GET /, POST /clonar)
  VozIA_Colab.ipynb notebook listo para Colab (se genera con generar_notebook.py)
.github/workflows/compilar-apk.yml   compila y publica el APK
```
