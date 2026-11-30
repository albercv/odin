# Guía de la prueba como cliente (encargo 31)

Para el propietario. Instalas Odín desde cero en una instancia aparte, como lo haría un cliente, y haces la primera carga del archivo de una empresa ficticia de unos 3.000 ficheros. Después preguntas desde tu IA y comparas con la verdad.

**Lo ejecutas tú.** El CTO ha preparado los datos, esta guía y las cifras, pero no ha levantado la pila ni ha recorrido la guía de punta a punta: lo que dice de la instalación sale del código y de las órdenes que ya se usan, no de haberla ejecutado.

## Antes de empezar: no tocar tu instalación

Tu instalación (pila `odin`, puertos 8080, 8088 y 8090, entrada `odin` de Claude Desktop) tiene una prueba a medias. Esta guía no la toca, siempre que sigas tres reglas:

1. **Nunca lances `make up` ni `make down` en la copia de la prueba.** El `compose.yaml` se llama `odin` por dentro y esas dos órdenes no le cambian el nombre: se engancharían a tu pila y a sus volúmenes. Comprobado el 2026-11-30 con `docker compose config`, que no arranca nada: sin `-p` ni `COMPOSE_PROJECT_NAME`, el nombre sale `odin`. Usa siempre la orden `odin-prueba` que se define en el paso 2.
2. **Puertos 18080, 18088 y 18090.** Estaban libres el 2026-11-30. Las órdenes de la instalación (`primera-carga`, `datos-prueba-*`) se niegan si una pila que no es `odin` apunta a los tuyos (D-099).
3. **Claude Desktop:** la prueba usa una entrada nueva, `odin-prueba`. No lances `make mcp-claude-desktop`: reescribe la entrada `odin`.

**Lo que sí se comparte:** el puente del lector OCR (puerto 8077) y Ollama (11434) del Mac. Si tu prueba a medias está leyendo o etiquetando, las dos se turnan y van más lentas. El 2026-11-30 el puente no respondía en el 8077 y su arranque automático no estaba cargado: arráncalo antes de la primera carga (paso 4 bis).

## Qué versión se instala

`develop` en `ad74b1a7` (22-11-2026), con la validación de GitHub en verde (ejecución 45063360828). Trae el encargo 30 (vínculos por identificador: versiones, rectificativas, suplementos). Lo que **no** trae, y se notará en la prueba:

- **Encargo 23** (limpiar los nombres de proyecto que descubre Odín): si buscas la lista en los textos, salen nombres mal recortados de Mirador («…CIF H-00000048»). Por eso la guía importa la lista.
- PDF mixto: las páginas escaneadas de un PDF que también tiene texto no pasan por el OCR (D-046).
- Un Word es una sola página en Odín, por largo que sea. El Word más largo de la prueba tiene unos 380.000 caracteres: no se ha comprobado que Odín lo guarde y lo indexe sin error (PostgreSQL limita cada índice de texto a 1 MB), ni qué hace la IA al leer una página así.

Un cliente instalaría `main`. Hoy `main` va por detrás de `develop`: para probar lo último, `develop`.

## Requisitos en el Mac

- Docker Desktop en marcha. Las imágenes y los volúmenes de la prueba ocupan varios GB dentro de la máquina virtual de Docker: el 2026-11-30 Docker tenía 13 GB recuperables (`docker system df`).
- **Disco del Mac:** el 2026-11-30 quedaban unos 10 GB libres (99 % usado). Los datos ocupan unos 400 MB y Odín guarda otra copia de los originales en su volumen. Haz sitio antes; no hay medida de cuánto ocupa la base con estos datos.
- Node 24 (el MCP de Claude Desktop) y el `python3` del equipo con Pillow (el generador). Los dos estaban el 2026-11-30.

## Paso 1. Generar el archivo de la empresa

Lo hace E2D, no el cliente. Desde la copia donde está el generador (rama `feature/prueba-cliente` hasta que entre en `develop`):

```
cd /Users/albercv/Documents/personalProjects/odin/.worktrees/prueba-cliente
python3 datos-prueba/prueba-cliente/generate.py --destino ~/OdinPruebaCliente/datos
```

**Ya está hecho:** el CTO lo generó el 2026-11-30 en `~/OdinPruebaCliente/datos` con esta misma orden. Para generarlo otra vez, borra esa carpeta: la orden no sobrescribe nada. Tarda unos 3 minutos y deja dos carpetas:

- `~/OdinPruebaCliente/datos/Archivo Administraciones Ribera`: lo que se sube. Unos 3.000 ficheros en carpetas como las de un despacho (`Comunidades/CP Calle Abeto 16/Actas/…`, `Escaneos sin clasificar`, `Correo`, `Descargas`…).
- `~/OdinPruebaCliente/datos/verdad`: lo que no se sube. `verdad.md` (reparto y casos sembrados), `preguntas.md` (unas 50 preguntas con respuesta, documento y página), `verdad.json` (todo, fichero a fichero) y `comunidades.txt` (la lista de comunidades, como la exportaría un programa de gestión).

Mirador (unos 270 ficheros) se copia de `.worktrees/mirador/experimentos/2026-11-14-caso-mirador`, que está fuera de git. Si no está, el generador avisa y sigue sin él.

Para ensayar antes con unos 180 ficheros: `--tamano pequena --destino ~/OdinPruebaCliente/datos-pequena`.

### Qué hay en el archivo (semilla 31)

| Formato | Ficheros |
|---|---|
| PDF con texto | 1.777 |
| Word (.docx) | 321 |
| PDF escaneado | 224 |
| Hoja de cálculo (.xlsx) | 155 |
| Correo (.eml, texto) | 142 |
| Texto (.txt) | 139 |
| Foto sin texto | 91 |
| Imagen escaneada (JPG o PNG) | 85 |
| PDF mixto (texto y páginas escaneadas) | 32 |
| Copias exactas | 25 |
| No se pueden subir (presentación, OpenDocument, Word antiguo, vacío, más de 50 MB) | 9 |

- **Tamaños:** 2.550 cortos, 300 largos (de 30 a 99 páginas, el 10 %) y 150 muy largos (de 152 a 492 páginas, el 5 %). Los muy largos son dossieres de cuentas con sus facturas, proyectos de obra con mediciones, libros diarios y registros de avisos; los largos, además, libros de actas, informes de evaluación del edificio, contratos con partes de visita y expedientes de deuda. Entre los largos hay 62 en Word y 44 hojas de cálculo.
- **De dónde sale:** 1.334 del archivo ficticio (en formatos de cliente), 270 de Mirador (tal cual), 450 largos y muy largos, 839 cortos de relleno (facturas, presupuestos, convocatorias, comunicaciones, avisos, correos y hojas de cuotas) y 107 de casos sembrados.
- **Datos enterrados:** cada documento largo lleva uno o dos datos que se preguntan hacia la mitad, con importes y números que no salen en el resto del texto. El contenido lo genera un programa con plantillas: las fechas, importes, viviendas y proveedores cambian, pero la forma de las frases se repite.
- **Casos sembrados:** versiones que sustituyen (con la cita «sustituye a la póliza nº …», en PDF, escaneo y Word), un suplemento que modifica, facturas rectificadas (una en foto), contradicciones, copias exactas, reimpresiones casi iguales, 18 documentos que no dicen su comunidad, 2 de toda la empresa, 25 escaneos de un original digital y un PDF mixto con el dato en la página escaneada.
- **Todo ficticio:** cada página lleva «Documento ficticio para pruebas de Odín.»; los CIF son `H-0000…` y `B-0000…`, y los correos, `@….invalid`.

## Paso 2. Instalar Odín desde cero

```
git clone https://github.com/albercv/odin.git ~/OdinPruebaCliente/odin
cd ~/OdinPruebaCliente/odin
git checkout --detach ad74b1a7
cp deploy/.env.example deploy/.env
```

En `deploy/.env` cambia:

| Variable | Valor |
|---|---|
| `ODIN_DB_OWNER_PASSWORD`, `ODIN_DB_APP_PASSWORD`, `ODIN_SETUP_TOKEN` | Valores nuevos; por ejemplo, la salida de `openssl rand -hex 24` para cada uno |
| `ODIN_PANEL_ORIGIN` y `ODIN_PUBLIC_URL` | `http://127.0.0.1:18088` |
| `ODIN_PANEL_PORT`, `ODIN_API_PORT`, `ODIN_MCP_PORT` | `18088`, `18080`, `18090` |
| `ODIN_READER_URL` | `http://host.docker.internal:8077` |
| `ODIN_READER_TOKEN` | El mismo que tiene tu `deploy/.env`. Si está vacío, déjalo vacío: `make serve` y el arranque automático arrancan el puente sin token. Cópialo tú y no lo pegues en el chat |
| `ODIN_TAGGER_URL` | `http://host.docker.internal:11434` (sin temas no se etiqueta nada; ver paso 4) |
| `ODIN_TAGGER_WINDOW` | `always` para que no espere a la noche, o déjalo en `22:00-07:00` |

Añade al final `COMPOSE_PROJECT_NAME=odin-prueba`. Después, en la terminal de la prueba (cada vez que abras una):

```
cd ~/OdinPruebaCliente/odin
export COMPOSE_PROJECT_NAME=odin-prueba INSTALACION_PROYECTO=odin-prueba
alias odin-prueba='docker compose -p odin-prueba -f deploy/compose.yaml --env-file deploy/.env'
odin-prueba config | head -1
```

La última orden no arranca nada: debe decir `name: odin-prueba`. Si dice `odin`, para aquí.

```
odin-prueba up -d --build --wait
docker compose ls
```

`docker compose ls` debe enseñar dos pilas: `odin` (la tuya, igual que antes) y `odin-prueba`.

## Paso 3. Crear la empresa y las personas

1. El grupo y su primer administrador, con el token del `.env` (la contraseña, de 12 caracteres o más, la eliges tú):

   ```
   set -a; . deploy/.env; set +a
   curl -X POST http://127.0.0.1:18080/v1/setup -H 'Content-Type: application/json' -d "{
     \"setupToken\": \"$ODIN_SETUP_TOKEN\", \"groupName\": \"Grupo Ribera (prueba)\",
     \"adminName\": \"Administración\", \"adminEmail\": \"admin@ribera.invalid\", \"password\": \"<la tuya>\"}"
   ```

2. Panel en `http://127.0.0.1:18088` (con `127.0.0.1`, no `localhost`). Crea la empresa **Administraciones Ribera** (código `RIB`) y elige que sus proyectos se llamen **Comunidades**.
   El administrador del grupo administra todas las empresas, así que con él puedes lanzar la primera carga; una empresa nueva nace sin temas. Las dos cosas están comprobadas en el código (`Actor.administers`, `CreateCompany`), no ejecutadas.
3. Crea dos personas que trabajan con su IA: **Marta Olivares Ríos** y **Javier Bermúdez Lara**. Dale a Marta su clave personal (`odin_…`) y guárdala para el paso 6. Javier sirve para probar que no ve lo que no le toca: su clave es opcional.

## Paso 4. Temas (opcional)

Sin temas no se etiqueta nada y la carga es mucho más corta. Con temas, Ollama lee **todo** el texto de cada documento en tramos de 6.000 caracteres, también los de 500 páginas: es la parte más larga de la carga (ver «Cuánto tarda»). Recomendación para la primera vuelta: sin temas. Si quieres probar el etiquetado, crea después unos pocos temas y mira cuánto avanza en una noche.

## Paso 4 bis. Arrancar el lector OCR

Sin el lector, los textos se leen y se clasifican igual, pero las 1.484 páginas escaneadas esperan en «pendiente de lector». Comprueba si responde:

```
curl -s http://127.0.0.1:8077/health
```

Si devuelve `{"status": "ok", …}`, ya está. Si no, arráncalo de una de estas dos maneras. Sirve a la vez a tu instalación y a la prueba, porque las dos lo llaman en el mismo puerto.

- **A mano, mientras dure la carga:** en una terminal aparte, que se queda ocupada:

  ```
  cd /Users/albercv/Documents/personalProjects/OCR
  make serve
  ```

  Escucha en `127.0.0.1:8077` con el modelo de 8 bits. Tarda en cargar el modelo: repite el `curl` hasta que responda. Se para con Ctrl+C.
- **Con el arranque automático** (encargos 21 y 24): desde la copia de tu instalación, `make lector-arranque-instalar CONFIRMAR=ARRANQUE`. Deja un agente de `launchd` en `~/Library/LaunchAgents` que lo arranca al iniciar sesión y lo reinicia si se cuelga. Es un cambio fuera del proyecto: decídelo tú. Para ver cómo está, `make lector-arranque-estado`; para quitarlo, `make lector-arranque-quitar`.

El puente lee como mucho 200 páginas por documento. El escaneo más largo de la prueba tiene 161.

## Paso 5. Primera carga

```
cd ~/OdinPruebaCliente/odin
INSTALACION_PROYECTO=odin-prueba make primera-carga CARPETA="$HOME/OdinPruebaCliente/datos/Archivo Administraciones Ribera"
```

La orden pide tu correo y tu contraseña, enseña el resumen y pregunta «¿Seguir?». Debe saltar, con su motivo, unos 9 ficheros: presentaciones, OpenDocument, Word antiguo, un PDF vacío y unos planos de más de 50 MB. La guía de siempre (`docs/guias/primera-carga.md`) explica el resto de la orden y del panel.

En el panel, en **Primera carga**:

1. **Lista de comunidades:** importa `~/OdinPruebaCliente/datos/verdad/comunidades.txt` (un nombre por línea). Así se prueba lo que haría un cliente con su programa de gestión, sin el problema de los nombres del encargo 23. Si pulsas «buscar en los textos», salen las 94 comunidades y 18 nombres sobrantes en 143 documentos («Residencial Los», «Residencial Mirador del Puerto (CIF H-00000048)»…), todos del archivo ficticio y de Mirador.
2. Espera a que termine la lectura (los escaneos tardan horas; ver abajo) y pulsa **«Lista terminada: clasificar»**.
3. Revisa las propuestas con `verdad/verdad.md` al lado: cada caso sembrado dice qué es verdad y qué debería proponer Odín hoy.
4. Asigna a Marta todas las comunidades y a Javier solo las dos que nombra `verdad/preguntas.md` al principio.

## Paso 6. Conectar tu IA

```
cd ~/OdinPruebaCliente/odin/mcp && npm ci && npm run build
cp ~/Library/Application\ Support/Claude/claude_desktop_config.json ~/OdinPruebaCliente/claude_desktop_config.antes.json
```

Cierra Claude Desktop del todo (Cmd+Q) y añade en `claude_desktop_config.json`, dentro de `mcpServers`, **junto a** la entrada `odin` y sin cambiarla:

```json
"odin-prueba": {
  "command": "/opt/homebrew/bin/node",
  "args": ["/Users/albercv/OdinPruebaCliente/odin/mcp/dist/stdio.js"],
  "env": { "ODIN_API_URL": "http://127.0.0.1:18080", "ODIN_ACCESS_KEY": "<la clave de Marta>" }
}
```

Comprueba la ruta de Node con `command -v node`. Abre Claude Desktop. En las conversaciones de la prueba, deja activo solo `odin-prueba` (o pide a la IA que use solo ese conector): las dos entradas tienen las mismas herramientas y la IA podría consultar tu instalación.

## Qué se ha comprobado sin levantar la pila

Con las clases de Odín de `ad74b1a7` (lectores, reglas de proyecto, duplicados y vínculos) sobre la carpeta completa, el 2026-11-30:

- **Lectores (PDFBox y POI):** cada fichero se detecta con su formato y da las páginas que dice la verdad; las 605 comprobaciones de dato y de página pasan, salvo una que no se puede hacer sin OCR (su fuente es un escaneo). Los escaneos no se pueden comprobar así: una página de un escaneo largo a 150 ppp se lee bien con Tesseract.
- **Buscar comunidades en los textos:** salen las 94 comunidades y 18 nombres sobrantes (paso 5).
- **Versiones y vínculos**, solo con los textos y sin OCR:
  - pólizas en PDF y en Word: propuesta de versión y vínculo «sustituye»;
  - póliza vieja escaneada: sin propuesta de versión, y el vínculo espera al OCR;
  - suplemento: vínculo «modifica» y ninguna versión;
  - factura rectificativa en PDF: vínculo «rectifica». La de la foto espera al OCR.
- **Reimpresiones:** 5 de las 12 salen como «versión» de su original por la fecha de impresión. Es una propuesta falsa que hay que rechazar.

No se ha comprobado nada que necesite la pila: la subida, el OCR real, la clasificación entera, el panel ni las respuestas de la IA.

## Paso 7. Preguntar

`verdad/preguntas.md` trae unas 50 preguntas: datos enterrados en documentos largos y muy largos (PDF, Word, hoja de cálculo y escaneo), casos sembrados, preguntas del archivo ficticio y de Mirador, y una de aislamiento para Javier. Cada una dice la respuesta esperada, el documento y la página en Odín, y qué debería hacer Odín hoy.

## Variante desordenada: un cliente sin ordenar

La carpeta de arriba está ordenada: cada documento en la carpeta de su comunidad. Un despacho real no suele estar así. La variante desordenada tiene los mismos 3.000 documentos, colocados como los tendría un despacho sin ordenar. Ya está generada en `~/OdinPruebaCliente/datos-desordenados`, con su propia `verdad`.

- **Dónde están:**
  - el 51 % sigue en la carpeta de su comunidad;
  - el 12 % está en la carpeta de otra comunidad;
  - el 36 % está en carpetas genéricas: `Escaneos/2024`, `Descargas`, `Escritorio`, `Documentos de Marta`, `Pendiente de archivar`, `Nueva carpeta (2)`, `Archivo antiguo/Caja 7`…
- **Nombres:** 1.154 ficheros tienen un nombre que no dice qué son (`Scan_20240412.pdf`, `doc0412.pdf`, `IMG_0412.jpg`, `Documento (3).docx`). Odín no mira el nombre del fichero para clasificar: mira la carpeta y el texto.
- **Textos:**
  - 289 documentos cortos no nombran su comunidad: solo la dirección abreviada («C/ Abeto, 16»), el CIF, el presidente o nada;
  - las hojas de cálculo tampoco la nombran en sus filas;
  - el resto, sí.
- **Para generarla otra vez:** `--organizacion desordenada`.

**Lo que propondrían las reglas de Odín**, medido sin levantar la pila. Mide las reglas de `ad74b1a7` (texto y carpeta) con la lista completa de comunidades, sin el modelo local, sobre los 2.573 documentos de comunidad con texto. Los escaneos no entran: no tienen texto hasta el OCR.

| Dónde está el documento | Propuesta alta y correcta | Propuesta baja, con la correcta entre los candidatos | Sin propuesta (modelo o «Sin ubicar») | **Propuesta alta y equivocada** |
|---|---|---|---|---|
| En su carpeta | 1.253 | 0 | 64 | 0 |
| En la carpeta de otra comunidad | 76 | 183 | 13 | **35** |
| En una carpeta genérica | 813 | 10 | 126 | 0 |
| **Total** | **2.142 (83 %)** | **193** | **203** | **35** |

- **El riesgo es la carpeta equivocada.** Un documento en la carpeta de otra comunidad cuyo texto no nombra la suya recibe una propuesta **alta y equivocada** por la carpeta: 35 con texto, y 44 escaneos más si se cuenta solo la carpeta, antes del OCR. Si se confirma el grupo sin mirarlo, ese documento lo verían los de otra comunidad.
- **Con D-129 (encargo 32, rama `feature/propuesta-por-carpeta`, aún no en `develop`):** la carpeta sola da una propuesta baja, y esos documentos se confirman uno a uno: ningún «Confirmar grupo» los incluye y la API rechaza confirmarlos en bloque. Medido igual, con las reglas de esa rama:

  | Variante desordenada | Antes (`ad74b1a7`) | Con D-129 |
  |---|---|---|
  | Altas equivocadas por la carpeta, documentos con texto | 35 | 0 |
  | Altas equivocadas por la carpeta, escaneos después del OCR | 12 | 0 |
  | Bien colocados que pasan de alta a baja | — | 153 con texto y 64 escaneos |
  | Documentos para confirmar uno a uno | — | 264 |

  Los 153 con texto son 58 hojas de cálculo, 46 documentos de Mirador que no nombran la comunidad y 49 cortos con solo el CIF, el presidente o nada; los escaneos son sobre todo fotos. En la ordenada no hay altas equivocadas; pasan a baja 270 bien colocados: 189 con texto (hojas de cálculo y Mirador) y 81 escaneos. Los escaneos se cuentan con el texto con el que se generaron: es lo que leería un OCR sin errores, no una lectura real.
- Lo que no dice su comunidad y está suelto se queda sin propuesta: lo decide el modelo local, que aquí no se ha medido, o tú, en «Sin ubicar».
- **Cómo probarla:** en una instancia limpia. Después de la ordenada, `odin-prueba down -v` y repite los pasos 2 a 7 con `~/OdinPruebaCliente/datos-desordenados/Archivo Administraciones Ribera`. No la cargues encima de la ordenada en la misma empresa: son los mismos ficheros y la subida los daría por repetidos.
- Fíjate en cuántos quedan en «Sin ubicar», cuántas propuestas bajas tienes que decidir y si alguna propuesta alta está equivocada. `verdad/verdad.json` dice, por documento, dónde está (`ubicacion`), cómo nombra su comunidad (`pista_de_comunidad`) y qué debería proponer Odín (`propuesta_de_proyecto_esperada`, aproximada por la pista). Esa propuesta ya sigue D-129: con `ad74b1a7`, lo que dice «baja, solo por la carpeta» sale con confianza alta.

## Cuánto tarda

Cifras medidas en este Mac (M3 Max, 36 GB) en otras cargas; con estos datos **no se ha medido nada**. El volumen sale de `verdad/verdad.md`.

| Fase | Volumen de esta carga | Medido antes | Estimación |
|---|---|---|---|
| Subida | 2.991 ficheros, unos 340 MB | 2.940 ficheros, 749 MB: 19 s (encargo 22) | Menos de un minuto |
| Lectura de texto | unas 58.000 páginas de PDF con texto, Word y hojas (51.488 páginas en Odín) | Sin medida por página | No medido |
| OCR | 1.484 páginas escaneadas | 4,2 s por página (encargo 22) y 13 s por página (instalación, 14-11) | De 1,7 a 5,4 horas |
| Clasificación | unos 3.000 documentos, con textos de hasta 492 páginas | 376 a 401 s con 2.805 documentos cortos | No medido: los textos largos pesan más en la comparación de duplicados |
| Etiquetado (solo con temas) | unos 16.400 tramos de 6.000 caracteres, sin contar Mirador | 2,7 a 3,3 s por documento corto, de 1 o 2 tramos (12-11) | Si cada tramo tardara 3 s, unas 14 horas; un tramo lleno no se ha medido |
| Tu revisión | unos 95 grupos de comunidad, más los casos sembrados | 295 clics con 300 proyectos (encargo 22) | Depende de ti |

Las cifras exactas de páginas, escaneos y tramos de tu carpeta están en `verdad/verdad.md`, apartado «Volumen».

## Al terminar

```
cd ~/OdinPruebaCliente/odin
odin-prueba down          # la para y conserva sus datos
odin-prueba down -v       # la para y borra sus datos (son ficticios)
```

Quita la entrada `odin-prueba` de Claude Desktop (o vuelve a la copia que hiciste en el paso 6) y reinícialo. Después puedes borrar `~/OdinPruebaCliente`. Tu pila `odin` no se ha tocado en ningún paso.
