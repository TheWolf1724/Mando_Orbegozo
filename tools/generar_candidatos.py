# Mando Orbegozo — Autor: TheWolf1724
"""Genera app/src/main/assets/candidatos.txt a partir de Flipper-IRDB (licencia CC0).

Uso: python tools/generar_candidatos.py <ruta del clon de Flipper-IRDB>
Orden: mandos Orbegozo, órdenes de encendido de otros calefactores y resto de sus órdenes.
"""
import pathlib
import subprocess
import sys

DESTINO = pathlib.Path(__file__).resolve().parents[1] / "app/src/main/assets/candidatos.txt"
ORBEGOZO = [
    "Heaters/Orbegozo/Orbegozo_RRE_1310_A.ir",
    "Fans/Orbrgozo/Orbegozo_SF0243.ir",
]
PROTOCOLOS = {"NEC": "NEC", "NECext": "NECEXT"}
ENCENDIDO = ("power", "on", "off", "on/off", "on_off", "pwr", "standby")


def git(repo, *args):
    return subprocess.run(["git", "-C", repo, *args], capture_output=True, check=True).stdout.decode("utf-8", "replace")


def senales(texto):
    actual = {}
    for linea in texto.splitlines() + ["name: _fin"]:
        if linea.startswith("#") or ":" not in linea:
            continue
        clave, valor = (x.strip() for x in linea.split(":", 1))
        if clave == "name":
            if "type" in actual:
                yield actual
            actual = {"name": valor}
        else:
            actual[clave] = valor


def entero(octetos):
    return int.from_bytes(bytes.fromhex(octetos.replace(" ", "")), "little")


def symphony(tiempos):
    """Valor de 12 bits si la captura tiene el formato del ventilador Orbegozo; si no, None."""
    if len(tiempos) < 24:
        return None
    bits = ""
    for i in range(0, 24, 2):
        marca, silencio = tiempos[i], tiempos[i + 1]
        if 1100 < marca < 1450:
            bits += "1"
        elif 330 < marca < 560:
            bits += "0"
        else:
            return None
    return int(bits, 2) if 6500 < silencio < 9500 else None


def linea(senal, origen):
    nombre = f"{origen}: {senal['name']}".replace(";", ",")
    if senal.get("type") == "parsed":
        protocolo = PROTOCOLOS.get(senal.get("protocol"))
        if protocolo is None:
            return None
        return (protocolo, "38000", f"{entero(senal['address']):X}", f"{entero(senal['command']):X}", nombre)
    tiempos = [int(x) for x in senal.get("data", "").split()]
    valor = symphony(tiempos)
    if valor is not None:
        return ("SYMPHONY", "38000", "0", f"{valor:X}", nombre)
    if not 2 <= len(tiempos) <= 600 or sum(tiempos) > 1_500_000:
        return None
    return ("RAW", senal.get("frequency", "38000"), "0", "0", nombre, ",".join(map(str, tiempos)))


def main(repo):
    ficheros = git(repo, "ls-tree", "-r", "--name-only", "HEAD", "Heaters", "Fireplaces").splitlines()
    otros = [f for f in ficheros if f.endswith(".ir") and f not in ORBEGOZO]
    grupos = ([], [], [])
    for ruta in ORBEGOZO + otros:
        origen = pathlib.PurePosixPath(ruta).stem.replace("_", " ")
        for senal in senales(git(repo, "show", f"HEAD:{ruta}")):
            es_encendido = senal["name"].lower() in ENCENDIDO or "power" in senal["name"].lower()
            if ruta in ORBEGOZO:
                grupo = 0
            elif es_encendido:
                grupo = 1
            elif senal.get("type") == "parsed":
                grupo = 2
            else:
                continue  # capturas en bruto que no son de encendido: no compensan el tiempo
            datos = linea(senal, origen)
            if datos:
                grupos[grupo].append(datos)
    vistos, salida = set(), []
    for datos in (d for g in grupos for d in g):
        clave = (datos[0], datos[2], datos[3], datos[5] if len(datos) > 5 else "")
        if clave not in vistos:
            vistos.add(clave)
            salida.append(";".join(datos))
    commit = git(repo, "rev-parse", "--short", "HEAD").strip()
    cabecera = [
        "# Mando Orbegozo — Autor: TheWolf1724",
        f"# Generado por tools/generar_candidatos.py desde github.com/Lucaslhm/Flipper-IRDB ({commit}), CC0 1.0.",
        "# PROTOCOLO;portadora;direccion;orden;nombre[;tiempos]",
    ]
    DESTINO.write_text("\n".join(cabecera + salida) + "\n", encoding="utf-8", newline="\n")
    print(f"{len(salida)} candidatos en {DESTINO}")


if __name__ == "__main__":
    main(sys.argv[1])
