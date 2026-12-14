# Guion Final y Notas de Producción — Trailer IOL Craft (HackaIOL 2026)

- **Archivo de video:** `docs/trailer/IOL_Craft_Trailer_HackaIOL_2026.mp4` (en este repo; `render.mjs` lo genera en `trailer/out/`)
- **Especificaciones:** 1920×1080 (16:9), 60 fps, H.264 (`yuv420p`, `+faststart`), audio estéreo 48 kHz AAC 192 kbps.
- **Duración exacta:** `58.0 s` (dentro del rango solicitado de 45–60 s).
- **Idioma:** Español rioplatense (`es-AR-TomasNeural`) con subtítulos sincronizados integrados en pantalla para verse sin sonido.
- **Música y SFX:** 100% originales y libres de derechos (compuestos proceduralmente en dos tonos: promo fintech tranquila con corte en seco a los `0:06`, impactos cinematográficos y banda épica de videojuego a 124 BPM en crescendo hasta los `0:55`, más golpe grave final en silencio para la firma).
- **Logos:** `docs/img/iolcraft-logo.jpg` y `docs/img/latverians-logo.jpg` usados exactamente como fueron entregados, sin redibujar.

---

## 1. Guion final (tiempos exactos, voz en off y textos en pantalla)

| Tiempo | Escena / Visual | Voz en off (y subtítulo) | Texto en pantalla |
|---|---|---|---|
| **0:00 – 0:06** | **Promo de IOL (sin Minecraft).** Dashboard luminoso del Simulador HackaIOL con gráficos de velas subiendo, media móvil violeta, cotizaciones (`AAPL`, `YPFD`, `AL30`, `PRCPPEB`) y armado de cartera. Música tranquila. | *(0:00.12–0:05.88)* *"Acciones, CEDEARs, bonos, fondos. Invertir con IOL es simple."* | — *(UI limpia del simulador)* |
| **0:06 – 0:09** | **La sorpresa.** Corte seco de música + glitch RGB + pixelación progresiva → las velas se transforman en bloques de Esmeralda y Redstone de Minecraft con mechas de cuarzo sobre deepslate. | *(0:06.18–0:08.91)* *"¿Y si llevaras tus inversiones de IOL… a Minecraft?"* | — |
| **0:09 – 0:12** | **Placas de logos.** `0:09–0:10.35`: *"LATVERIANS PRESENTA"* + logo de Latverians. `0:10.35–0:12`: impacto + onda expansiva + logo de IOL Craft. | *(Sin voz — impactos musicales)* | *"LATVERIANS PRESENTA"* → *"Llevamos IOL a Minecraft."* |
| **0:12 – 0:19** | **Revelación del Edificio IOL.** Acercamiento aéreo al templo neoclásico (6 columnas de cuarzo, frontón violeta con `IOL`, esmeralda en la cúspide, portón de hierro) → *speed ramp* hacia el salón interior de mármol con Terminal, aldeanos con carteles y Pizarra IOL conectada. | *(0:12.60–0:15.52)* *"Ahora, en cada aldea, hay un Edificio IOL."* | Tarjeta lateral `PIZARRA IOL · CONECTADO` |
| **0:19 – 0:22** | **Esmeraldas = saldo.** Inventario de Minecraft con `160 esmeraldas` vinculado a `$160.000 ARS` (`1 esmeralda = $1.000`). | *(Sin voz — beat musical)* | *"Tus esmeraldas = tu saldo para INVERTIR en IOL"* |
| **0:22 – 0:28** | **Terminal IOL (orden a mercado + SL/TP).** Menú vanilla 9×3 → `CEDEARs` → `Apple` (tooltip real con precio, variación %, máx/mín 52 sem) → `Confirmar` → aparece el `Certificado CEDEAR AAPL ×1` (dorado) en la hotbar + badges `Stop Loss -10%` y `Take Profit +15%`. | *(0:22.30–0:24.51)* *"Comprá en la Terminal, al precio de mercado."* | Menú real + chat `[IOL] Compraste 1 Apple a mercado (orden n° 48291).` |
| **0:28 – 0:38** | **Aldeanos agentes (Herrero YPF).** Cartel flotante verde *"Vendo YPF a 30 esmeraldas"* vs Pizarra `32e` → pantalla de oferta con motivo, vencimiento y aviso *"Orden límite (puede no ejecutarse)"* → aceptar → cuenta regresiva amarilla → *"¡ORDEN EJECUTADA!"* y llegada automática del Certificado blanco de YPF. | *(0:28.40–0:32.74)* *"O aprovechá las ofertas de los aldeanos: agentes de IA conectados al MCP de IOL."* | *"Si vence, tus esmeraldas vuelven."* → *"¡ORDEN EJECUTADA!"* |
| **0:38 – 0:42** | **Clérigo + Nitwit.** Clérigo con cartel dorado (*"Tenés el 80% en una sola acción"*) y corte humorístico al Aldeano tonto (*"¡TSLA a la luna! ¡Comprá todo!"* + aclaración de no timbear). | *(Sin voz — ritmo rápido)* | *"Invertí con criterio, no a lo loco."* |
| **0:42 – 0:46** | **Bóveda IOL + Progresión.** Bóveda subterránea de deepslate/oro/esmeraldas → menú con cartera diversificada (4/4) y órdenes pendientes → fanfarria y título oficial de Minecraft **`Nivel 3: Diversificado`** (`"Inversor diversificado"`). | *(0:42.30–0:43.94)* *"Armá tu cartera y subí de nivel."* | `Nivel 3: Diversificado` · `Título desbloqueado: "Inversor diversificado"` |
| **0:46 – 0:51** | **Pantalla dividida.** Izquierda: confirmación en Minecraft. Derecha: haz de datos hacia el backend ejecutando las tools reales del MCP (`get_asset_quote` → `validate_order` → `Tripwire simulador` → `place_order`) + tarjeta de orden `#48292` creada en el Simulador HackaIOL. | *(Sin voz — clímax musical)* | *"IA + MCP de IOL, operando de verdad"* |
| **0:51 – 0:55** | **Cierre.** Edificio IOL de noche iluminado con lámparas de redstone → corte al Monumento de Latverians en spawn → logo de IOL Craft pantalla completa + `"HackaIOL 2026"` + línea legal. | *(0:51.18–0:54.76)* *"IOL Craft. Tus inversiones, en tu mundo."* | *"HackaIOL 2026"* + *"Mod no oficial para Minecraft. Demo con el simulador de la HackaIOL. No es asesoramiento financiero."* |
| **0:55 – 0:58** | **Firma final.** Pantalla negra con el logo de Latverians en el centro y `"Made by Latverians"` debajo. Sin voz; solo un golpe grave final. | *(Sin voz — golpe grave final)* | *"Made by Latverians"* |

---

## 2. Notas sobre tomas no grabadas en vivo (transparencia §8)

Como la producción se realizó desde entorno CLI sin acceso interactivo al cliente gráfico 3D de Minecraft ni a la web autenticada del simulador:

1. **Tomas en vivo del cliente Minecraft (modo espectador / juego en tiempo real):** no se capturó video directo del cliente de Minecraft (`runClient`). En su lugar, cada escenario del mod (Edificio IOL día y noche, salón interior, Herrero, Clérigo, Nitwit, Bóveda subterránea y Monumento de Latverians) se generó con máxima fidelidad bloque por bloque respecto de `Building.java` y `Monument.java`, y se animó a 60 fps con réplicas exactas de los menús GUI, tooltips, carteles flotantes, chat `[IOL]` y hotbar definidos en el código Java del mod.
2. **Pizarra de cotizaciones "moviéndose":** en el código real (`Board.java`), la Pizarra consiste en 5 carteles de madera en la pared trasera que se actualizan cada ~60 s (no tiene mecanismo físico de pistones), por lo que se mostró como cartel de cotizaciones conectado a IOL sin inventar mecanismos inexistentes.
3. **Captura en vivo de una orden venciendo por tiempo real:** al ser sábado (mercado cerrado), el flujo completo de orden límite muestra la oferta, el aviso de vencimiento (*"Si vence, tus esmeraldas vuelven."*), la cuenta regresiva y la ejecución con llegada automática del Certificado.
4. **Capturas de pantalla del portal web del simulador HackaIOL:** para la promo inicial (`0:00–0:06`) y la tarjeta de la pantalla dividida (`0:46–0:51`) se construyeron vistas propias fieles al simulador HackaIOL y a las tools reales del MCP (`get_asset_quote`, `validate_order`, `place_order`) sin exponer credenciales, `access_key` ni datos de cuentas reales.

> **Tip:** si después graban clips crudos reales de Minecraft (`.mov`/`.mp4`) en `trailer/assets/`, el pipeline en `trailer.html` + `render.mjs` puede intercambiar las imágenes de fondo por `<video>` reales en minutos.
