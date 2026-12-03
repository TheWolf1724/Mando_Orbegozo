# Mando Orbegozo

Aplicación Android que sustituye el mando infrarrojo de un calefactor Orbegozo Confort Plus con
el emisor IR del móvil. Incluye un explorador que prueba códigos y portadoras hasta dar con los
del aparato, y se actualiza sola desde GitHub.

Probada en compilación y pruebas unitarias. Los códigos del Confort Plus no están publicados:
hay que encontrarlos con el explorador o capturarlos del mando original.

## Requisitos

- Android 8.0 o posterior con emisor infrarrojo (pensada para el Xiaomi Poco X4 Pro).

## Instalación

1. Descarga `MandoOrbegozo-X.Y.Z.apk` de [Releases](https://github.com/TheWolf1724/Mando_Orbegozo/releases).
2. Ábrelo en el móvil y permite instalar apps desde ese origen.

Las siguientes versiones se instalan desde la propia app.

## Cómo encontrar los códigos

1. Enchufa el calefactor y enciende su interruptor. Apunta el móvil a su receptor, a 1-2 m.
2. En **Explorador**, empieza por **Conocidos** (mandos Orbegozo y otros calefactores) con 38 kHz.
3. Cuando el aparato reaccione (pitido, luz o pantalla), pulsa **Este funciona**.
4. Toca los últimos códigos enviados hasta dar con el que reacciona, prueba 36, 38 y 40 kHz,
   elige el botón y pulsa **Guardar**.
5. Si los conocidos no responden, vuelve a probarlos con las tres portadoras y después pasa a
   **NEC**, **Symphony 12** y el resto.

Cuando aparezca el primer código, los demás botones del mando casi siempre usan el mismo
protocolo y la misma dirección: pon solo esa dirección en el explorador y barre sus órdenes.

El barrido se puede pausar y retomar; recuerda la posición de cada protocolo (cambiar las
portadoras la reinicia).

**No dejes el barrido sin vigilancia.** Está mandando órdenes a un calefactor: ten el aparato a la
vista, sin nada que lo tape, y comprueba que queda apagado al terminar. La app se pausa sola cada
5 minutos.

## El mando

- Botones de partida: Encendido, Subir, Bajar, Máximo, Fijar, Temporizador y Modo.
- **Editar** permite renombrar, añadir, ordenar y borrar botones, y escribir un código a mano.
- **Máximo** repite el código de Subir 25 veces. Cambia el número o dale un código propio.

## Plan B: capturar el mando original

Con un Arduino o ESP32 y un receptor TSOP1838/VS1838B, carga
[`arduino/captura_ir/captura_ir.ino`](arduino/captura_ir/captura_ir.ino) (el cableado está en su
cabecera), pulsa cada botón del mando y pega la línea `RAW 38000: ...` en la app:
**Mando > Editar > botón > Captura**.

## Actualización remota

La app consulta como mucho una vez al día (o al pulsar **Buscar actualizaciones ahora**) la
última publicación de este repositorio. Antes de instalar comprueba que la descarga está íntegra
(tamaño y SHA-256); además, Android solo la acepta si está firmada con la misma clave. No se envía ningún dato. Se mantienen las tres
últimas versiones publicadas.

## Compilar

Abre la carpeta con Android Studio, o desde la consola con JDK 17 y el SDK de Android
(plataforma 37):

```
gradlew.bat testDebugUnitTest assembleDebug
```

La APK de depuración queda en `app/build/outputs/apk/debug/`. La de publicación se firma si existe
`~/.mandoorbegozo/keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`).

## Créditos y licencia

- Códigos de partida: [Flipper-IRDB](https://github.com/Lucaslhm/Flipper-IRDB) (CC0 1.0).
- Licencia MIT. Autor: TheWolf1724. Proyecto no afiliado a Orbegozo.
