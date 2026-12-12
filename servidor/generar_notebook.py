"""Genera VozIA_Colab.ipynb incrustando app.py. Ejecuta: python generar_notebook.py"""
import json
import pathlib

aqui = pathlib.Path(__file__).parent
app_py = (aqui / "app.py").read_text(encoding="utf-8")


def md(texto):
    return {"cell_type": "markdown", "metadata": {}, "source": texto}


def code(texto):
    return {"cell_type": "code", "metadata": {}, "execution_count": None,
            "outputs": [], "source": texto}


celdas = [
    md("# 🎙️ Servidor de clonación VozIA (gratis en Colab)\n\n"
       "1. Menú **Entorno de ejecución → Cambiar tipo de entorno → GPU T4**.\n"
       "2. Menú **Entorno de ejecución → Ejecutar todas**.\n"
       "3. Vuelve a la app: si guardaste tu código como secreto **VOZIA_CODIGO** (ícono 🔑 a la izquierda), se conecta sola. Si no, copia la **URL** y la **clave** del final.\n\n"
       "La URL cambia cada vez que reinicias. Colab gratis se apaga tras un rato sin uso.\n\n"
       "⚠️ Clona solo voces propias o de personas que te dieron permiso. "
       "XTTS-v2 usa la licencia Coqui Public Model License (uso no comercial)."),
    md("### 🔗 Tu código de la app\n"
       "Pega aquí el código que copiaste en VozIA (botón *📋 Copiar mi código*). "
       "Si ya lo guardaste como secreto `VOZIA_CODIGO` (ícono 🔑), déjalo vacío."),
    code('CODIGO_APP = ""  # @param {type:"string"}'),
    code("!pip install -q coqui-tts fastapi uvicorn python-multipart"),
    code("%%writefile app.py\n" + app_py),
    code(
        "import os, re, json, time, secrets, subprocess, urllib.request\n"
        "\n"
        "CLAVE = secrets.token_hex(3)\n"
        "env = dict(os.environ, CLAVE=CLAVE, COQUI_TOS_AGREED='1')\n"
        "servidor = subprocess.Popen(\n"
        "    ['python', '-m', 'uvicorn', 'app:app', '--host', '0.0.0.0', '--port', '8000'],\n"
        "    env=env, stdout=open('servidor.log', 'w'), stderr=subprocess.STDOUT)\n"
        "\n"
        "if not os.path.exists('cloudflared'):\n"
        "    urllib.request.urlretrieve('https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-amd64', 'cloudflared')\n"
        "    os.chmod('cloudflared', 0o755)\n"
        "tunel = subprocess.Popen(['./cloudflared', 'tunnel', '--url', 'http://localhost:8000', '--no-autoupdate'],\n"
        "                         stdout=open('tunel.log', 'w'), stderr=subprocess.STDOUT)\n"
        "\n"
        "url = None\n"
        "for _ in range(60):\n"
        "    m = re.search(r'https://[a-z0-9-]+\\.trycloudflare\\.com', open('tunel.log').read())\n"
        "    if m:\n"
        "        url = m.group(0); break\n"
        "    time.sleep(1)\n"
        "\n"
        "print('Cargando el modelo XTTS-v2 (1-3 minutos la primera vez)...')\n"
        "for _ in range(600):\n"
        "    try:\n"
        "        if json.load(urllib.request.urlopen('http://localhost:8000/'))['listo']:\n"
        "            break\n"
        "    except Exception:\n"
        "        pass\n"
        "    if servidor.poll() is not None:\n"
        "        print(open('servidor.log').read()[-3000:]); raise SystemExit('El servidor se detuvo')\n"
        "    time.sleep(2)\n"
        "\n"
        "# Conexión automática con la app (secreto VOZIA_CODIGO de Colab)\n"
        "codigo = (globals().get('CODIGO_APP') or '').strip()\n"
        "if not codigo:\n"
        "    try:\n"
        "        from google.colab import userdata\n"
        "        codigo = (userdata.get('VOZIA_CODIGO') or '').strip()\n"
        "    except Exception as e:\n"
        "        print('ℹ️ Sin código de la app: usa la URL y la clave de abajo.')\n"
        "if codigo and url:\n"
        "    try:\n"
        "        aviso = json.dumps({'url': url, 'clave': CLAVE}).encode()\n"
        "        urllib.request.urlopen(urllib.request.Request('https://ntfy.sh/' + codigo, data=aviso, method='POST'), timeout=20)\n"
        "        print('📲 Enviado a la app: vuelve a VozIA y se conectará sola.')\n"
        "    except Exception as e:\n"
        "        print('⚠️ No se pudo avisar a la app:', e)\n"
        "\n"
        "print('\\n✅ LISTO. Pega esto en la app VozIA:')\n"
        "print('   URL  :', url or 'no se pudo crear el túnel, revisa tunel.log')\n"
        "print('   Clave:', CLAVE)\n"
        "print('\\nDeja esta pestaña abierta mientras uses la app.')"
    ),
    md("Si algo falla, ejecuta la celda de abajo para ver el registro del servidor."),
    code("!tail -n 40 servidor.log"),
]

nb = {"cells": celdas, "metadata": {"accelerator": "GPU", "colab": {"gpuType": "T4"},
                                   "kernelspec": {"name": "python3", "display_name": "Python 3"}},
      "nbformat": 4, "nbformat_minor": 0}
(aqui / "VozIA_Colab.ipynb").write_text(json.dumps(nb, ensure_ascii=False, indent=1), encoding="utf-8")
print("OK -> VozIA_Colab.ipynb")
