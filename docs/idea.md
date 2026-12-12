# **Prompt para Claude: construí IOL Craft**

Claude, vas a construir **IOL Craft**, un mod jugable de Minecraft, para la HackaIOL 2026, la hackatón de InvertirOnline (IOL). Tenemos un solo día, así que priorizá que la demo funcione de punta a punta antes de pulir detalles. Abajo tenés el contexto, las reglas del juego, lo que tiene que hacer el mod, cómo se tiene que ver, cómo armarlo y qué entregar.

## **1\. Contexto**

* **IOL** es un broker argentino. Su **MCP** (https\://mcp.invertironline.com) permite que un agente de IA consulte el mercado y opere una cuenta: cotizaciones, cartera, órdenes a mercado y límite, cancelar órdenes, stop loss, take profit y suscripción a FCI.  
* **La consigna** de la hackatón es construir algo con IA sobre ese MCP. Nuestra idea es llevar IOL a Minecraft, con aldeanos que son agentes de IA y operan a través del MCP.  
* **Para la demo**, el MCP está conectado a un simulador de la HackaIOL, porque es sábado y el mercado está cerrado. Tiene permiso para comprar y vender, y no se mueve plata real.  
* **El equipo** se llama Latverians.

**La idea en una frase:** en cada aldea hay un Edificio IOL donde comprás y vendés en la Terminal al precio de mercado, o aceptás las ofertas de los aldeanos, que son agentes de IA que operan tu cuenta de IOL por el MCP.

## **2\. Reglas del juego**

Respetá estas reglas en todo el mod:

* **Esmeraldas \= saldo de IOL:** las esmeraldas representan la plata de la cuenta del jugador, con una equivalencia fija y configurable (por defecto, 1 esmeralda \= \$1.000). Para operar se usa siempre el saldo real: si el jugador tiene esmeraldas pero no tiene saldo en IOL, la operación se rechaza.  
* **Una sola cuenta:** todo sale de la cuenta del jugador. Los aldeanos no tienen plata propia.  
* **Sin chat:** todo se hace con menús (pantallas GUI). Nunca se escribe en el chat para operar.  
* **Nada sin confirmación:** ninguna orden se crea sin que el jugador la confirme en un menú.  
* **Certificados:** cada inversión es un ítem que refleja una posición real. No se puede tirar, regalar ni intercambiar. Si se pierde, se recupera en la Bóveda.

## **3\. Qué tiene que hacer el mod**

### **3.1 Edificio IOL**

Hay uno **en cada aldea**, siempre, generado igual que la herrería o la iglesia. Está inspirado en el **antiguo edificio de la Bolsa de Nueva York, en Wall Street**. No es de madera: es una **fortaleza de piedra** y tiene que verse **épica**, sobre todo por fuera. Es el edificio más alto e imponente de la aldea.

**Por fuera:**

* Fachada de templo clásico: escalinata ancha, una hilera de columnas altas y un frontón triangular con relieves.  
* Materiales de fortaleza: piedra pulida, ladrillos de piedra, cuarzo, deepslate y detalles de oro. Muros gruesos, base elevada y portón de hierro.  
* **El símbolo de IOL bien grande en el frontón**, hecho con bloques y estandartes, iluminado de noche para que se vea desde toda la aldea. Te adjuntamos la imagen del símbolo junto con este prompt.  
* Redstone: la Pizarra de cotizaciones se mueve en la fachada, el portón se abre solo y las luces se prenden al anochecer.  
* Fachada con profundidad (columnas que sobresalen, escalones, molduras), mezcla de texturas de piedra y una plaza con faroles y árboles alrededor.  
* Mismo diseño en todas las aldeas; solo cambian detalles según el bioma (por ejemplo, arenisca en el desierto o nieve en el techo en la tundra).

**Por dentro:**

* **Pizarra de cotizaciones:** cartel gigante con precios del MCP, visible desde la plaza.  
* **Terminal IOL:** bloque que abre el menú para comprar y vender a mercado.  
* **Puestos de los aldeanos agentes:** cada aldeano atiende su puesto con su oferta en un cartel sobre la cabeza.  
* **Bóveda:** bloque que muestra la cartera y las órdenes pendientes, y donde se recuperan los Certificados perdidos.

### **3.2 Terminal IOL: órdenes a mercado**

1. Clic derecho en la Terminal abre el menú.  
2. El jugador elige el tipo de instrumento y el activo (por ejemplo, CEDEARs y después Apple). El menú muestra el precio actual, la variación del día y el máximo y mínimo de 52 semanas.  
3. Elige comprar o vender y la cantidad. El menú muestra el total en esmeraldas y en pesos.  
4. Confirma. El backend crea la orden a mercado por el MCP.  
5. Cuando se ejecuta, aparece el Certificado en el inventario y se descuentan las esmeraldas (o al revés, si vendió).

Desde la Terminal también se pueden poner stop loss y take profit sobre una posición.

### **3.3 Aldeanos agentes: ofertas con órdenes límite**

Cada aldeano es un agente de IA con una especialidad y una personalidad. No conversa: publica una oferta en un cartel sobre su cabeza, por ejemplo "Vendo YPF a 30" mientras la Terminal muestra 32, o "Compro Apple a 20". Si el jugador la acepta, el aldeano crea una **orden límite** en su cuenta por el MCP.

| Oficio | Especialidad | Qué publica |
| :---- | :---- | :---- |
| **Granjero** | FCI | Suscripción a fondos |
| **Bibliotecario** | Bonos y letras | Compra y venta de bonos, con precios prudentes |
| **Herrero** | Acciones argentinas | Compra y venta de acciones locales |
| **Cartógrafo** | CEDEARs | Compra y venta de empresas de afuera |
| **Clérigo** | Asesor de cartera | No opera: su cartel muestra un consejo sobre la cartera, por ejemplo "Tenés el 80% en una sola acción" |
| **Nitwit** | Ninguna | No opera: su cartel grita lo que subió ayer, para mostrar qué no hacer |

**Cómo arma una oferta:**

1. Consulta el MCP: precio actual, máximo y mínimo de 52 semanas y contexto de mercado. Para las ofertas de compra, mira qué tiene el jugador en su cartera.  
2. Elige un activo de su especialidad y un precio según su personalidad: uno paciente pone precios más lejos del mercado (rinden más, se ejecutan menos); uno ansioso, más cerca.  
3. Escribe el motivo en una frase, con los datos que consultó.  
4. Publica la oferta en su cartel, con su vencimiento. Si vence sin que nadie la acepte, arma una nueva.

**El menú de la oferta** (clic derecho en el aldeano) muestra el activo, el precio de la oferta y el de la Terminal, el total en esmeraldas y en pesos, cuándo vence la orden, el motivo del aldeano y un aviso de que puede no ejecutarse. Tiene botones para aceptar o cancelar.

**Después de aceptar:**

* **Pendiente:** las esmeraldas (o el Certificado, si es una venta) quedan reservadas. La orden se ve en la Bóveda y en un cartel con cuenta regresiva sobre el aldeano, y se puede cancelar desde su menú.  
* **Ejecutada:** el Certificado (o las esmeraldas) aparece solo en el inventario.  
* **Vencida:** lo reservado vuelve solo al inventario.  
* **Inventario lleno:** lo que llega va a la Bóveda.

**Reglas de los agentes:** solo publican ofertas de su especialidad; sus precios no se alejan del mercado más de un límite configurable; siempre muestran el vencimiento; no prometen ganancias; respetan un tope por operación y por día.

### **3.4 Certificados**

| Instrumento | Ítem | Valor |
| :---- | :---- | :---- |
| **Acciones (YPF, GGAL)** | Certificado de acción, borde blanco | Precio real de IOL |
| **CEDEARs (AAPL, TSLA)** | Certificado de CEDEAR, borde dorado | Precio real, con el tipo de cambio implícito |
| **Bonos y letras (AL30)** | Certificado de bono, borde celeste | Cotización real |
| **FCI** | Certificado de FCI, borde verde | Cuotaparte real |

Cada Certificado guarda el ticker, el tipo, la cantidad y el precio de compra, y su tooltip muestra el valor actual en esmeraldas y en pesos.

### **3.5 Progresión**

Premia invertir con criterio, no ganar rápido. Los premios son aldeanos nuevos y cosméticos, nunca ventajas compradas con plata.

| Nivel | Cómo se gana | Qué desbloquea |
| :---- | :---- | :---- |
| **1\. Ahorrista** | Primera inversión en la Terminal: un FCI o un bono | Ofertas del granjero y del bibliotecario |
| **2\. Inversor** | Primera oferta de un aldeano ejecutada | Ofertas del herrero y del cartógrafo |
| **3\. Diversificado** | Cuatro tipos de instrumentos en cartera | El clérigo, decoraciones para el Edificio y el título "Inversor diversificado" |

### **3.6 Créditos: la firma de Latverians**

* Al crear un mundo, en el spawn aparece un monumento con el nombre **IOL Craft**, el nombre del equipo, **Latverians**, y su escudo.  
* El escudo es un estandarte original inspirado en Latveria, el país de Doctor Doom: verde y gris hierro, con una máscara de metal. Diseñalo vos con patrones de estandarte; no copies arte oficial de Marvel.  
* Poné a Latverians como autores en los metadatos del mod.

## **4\. Estilo visual**

Para todas las construcciones, inspirate en estos youtubers de Minecraft. Los dos marcados con ★ son la referencia principal.

| Youtuber | Qué tomar de él |
| :---- | :---- |
| **Mumbo Jumbo ★** | Redstone: todo lo que se mueve o se automatiza (Pizarra, carteles de ofertas, Bóveda, portón, luces) |
| **JeracraftTV ★** | Casas y estructuras con mucho detalle: el Edificio IOL y la plaza tienen que verse como un build suyo |
| **Grian, Goodtimeswithscar, BdoubleO100, Keralis, fWhip, GeminiTay** | Builds grandes y detallados de Hermitcraft |
| **BigTonyMC, Mythical Sausage, Biffa, Dragnoz, WiederDude, TrixyBlox** | Tutoriales de builds y diseño de survival |

## **5\. Cómo armarlo**

* **Mod Fabric** (Java 21, Minecraft 1.21.1): Edificio IOL como estructura que se agrega a las aldeas, bloques Terminal y Bóveda, menús, carteles de los aldeanos, ítems Certificado y monumento del spawn. Habla con el backend por HTTP local.  
* **Backend en Python:** motor de agentes (Claude API con las herramientas del MCP de IOL), creación y seguimiento de órdenes, conversión entre esmeraldas y pesos, y entrega automática de Certificados y esmeraldas cuando una orden se ejecuta o vence.  
* **Conexión al MCP:** antes de usarlo, listá las herramientas que expone el servidor y usá esos nombres; no los inventes. La URL y el token van en variables de entorno, nunca en el código.  
* **Modo de prueba:** agregá un modo con precios falsos para que el mod funcione aunque el MCP no responda. Se elige en la configuración.  
* **Configuración:** en un archivo, la equivalencia de la esmeralda, el límite de precio de las ofertas, los topes por operación y por día, y el modelo de Claude que usan los agentes.

## **6\. Seguridad**

* Ninguna orden sin confirmación en un menú.  
* Topes por operación y por día, y precios de los aldeanos acotados respecto del mercado.  
* Las credenciales de IOL no pasan por el juego: el backend las toma de variables de entorno.  
* El mod no usa el logo de Minecraft como propio ni vende ítems o ventajas por plata.  
* Las ofertas muestran su motivo, pero no son asesoramiento: decide el jugador.

## **7\. Prioridades para hoy**

Trabajá en este orden y dejá cada paso funcionando antes de pasar al siguiente:

1. Backend conectado al MCP (o al modo de prueba): precios y creación de órdenes.  
2. Terminal: comprar y vender a mercado, y recibir el Certificado en el inventario.  
3. Un aldeano agente (el herrero, con YPF): cartel con oferta, menú, orden límite, y entrega o devolución automática.  
4. Edificio IOL épico con el símbolo de IOL, generado en las aldeas.  
5. Monumento de Latverians en el spawn.  
6. Resto de los aldeanos, Bóveda, stop loss y take profit, y progresión.

## **8\. Qué entregar**

* El código del mod y del backend, que compilen y corran.  
* Un README con los pasos para instalar, configurar las variables de entorno, levantar el backend y abrir el juego.  
* El archivo de configuración con valores por defecto.  
* Una lista corta de lo que quedó pendiente y de las decisiones que tomaste por tu cuenta.

## **9\. Cómo trabajar**

* Si algo es ambiguo, elegí la opción más simple que mantenga la demo funcionando y anotala en el README.  
* Preguntanos solo si estás bloqueado, por ejemplo si falta el token del MCP.  
* Si el MCP no permite elegir el vencimiento de una orden límite, usá el que tenga por defecto y mostralo en el menú.  
* Probá cada paso: compilá, abrí el juego y verificá que funcione antes de seguir.

