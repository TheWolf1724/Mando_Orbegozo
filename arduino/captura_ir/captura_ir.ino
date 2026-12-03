// Mando Orbegozo — Autor: TheWolf1724
//
// Plan B: captura las señales del mando original con un receptor TSOP1838 / VS1838B.
// Válido para Arduino (Uno, Nano...) y ESP32. No usa librerías.
//
// Cableado (COMPRUEBA la hoja de datos de tu receptor, el orden de patillas cambia):
//   VS1838B, de frente a la lente:        OUT  GND  VCC
//   Vishay TSOP18xx clásico, de frente:   GND  VS   OUT
//   VCC  -> 5V (Arduino) o 3V3 (ESP32; nunca 5V, OUT iría a la entrada)
//   GND  -> GND
//   OUT  -> pin 2 (Arduino) o GPIO 15 (ESP32)
//
// Uso: abre el monitor serie a 115200, pulsa un botón del mando a unos 20 cm del receptor y
// copia la línea "RAW 38000: ..." en la app (Mando > Editar > botón > Captura).
//
// El receptor está sintonizado a 38 kHz y no mide la portadora: si el aparato no responde a la
// captura, prueba en la app 36 y 40 kHz.

#if defined(ESP32)
const int PIN_IR = 15;
#else
const int PIN_IR = 2;
#endif

const int MAX_TIEMPOS = 400;                 // 2 bytes cada uno: cabe en un Uno
const unsigned long FIN_DE_SENAL_US = 20000; // silencio que da la pulsación por terminada

uint16_t tiempos[MAX_TIEMPOS];

void setup() {
  Serial.begin(115200);
  pinMode(PIN_IR, INPUT);
  delay(500);
  Serial.println(F("MANDO ORBEGOZO - captura IR - by TheWolf1724"));
  Serial.println(F("Pulsa un boton del mando..."));
}

void loop() {
  // En reposo la salida del receptor está en alto; la señal empieza cuando baja.
  if (digitalRead(PIN_IR) == HIGH) return;

  int n = 0;
  int nivel = LOW;
  unsigned long inicio = micros();
  while (n < MAX_TIEMPOS) {
    while (digitalRead(PIN_IR) == nivel) {
      if (micros() - inicio > FIN_DE_SENAL_US) goto fin;
    }
    unsigned long ahora = micros();
    tiempos[n++] = (uint16_t)(ahora - inicio);
    inicio = ahora;
    nivel = !nivel;
  }
fin:
  if (n < 8) return; // ruido

  Serial.print(F("RAW 38000: "));
  for (int i = 0; i < n; i++) {
    if (i > 0) Serial.print(',');
    Serial.print(tiempos[i]);
  }
  Serial.println();
  if (n == MAX_TIEMPOS) Serial.println(F("(señal recortada: suelta antes el boton)"));
  Serial.print(n);
  Serial.println(F(" tiempos. Pulsa otro boton..."));
  delay(300);
}
