# Clasificación de la primera carga sólida (encargo 37, D-136 H1)

## Problema

En la demo del servidor, con `-Xmx1g`, la clasificación de 2.626 documentos paró sin guardar nada ni dejar error, y el lote se quedó en `READING`. Con `-Xmx2g` terminó, pero con 1.853 MB vivos como máximo.

Causa leída en el código:
- `ClassifyIntake.classify` carga el texto de todo el lote (`intakeReadyDocuments`);
- `DuplicateFinder.prepare` guarda, por documento, un `LinkedHashSet<String>` de tejas de 5 palabras, unos 120 bytes por teja;
- todo se guarda al final, en una transacción.

## Decisiones

1. **Ningún fallo en silencio.**
   - **Planificador:** `IntakeClassificationScheduler` captura `Throwable` y lo registra.
   - **Un fallo por lote:** `ClassifyIntake` captura cualquier `Throwable` de la clasificación de un lote, marca el lote con el fallo y lo relanza envuelto, con el lote en el mensaje, para que el planificador lo registre.
   - **Interrupción:** al empezar a clasificar un lote se guarda `classification_started_at`. Si una pasada encuentra un lote con esa marca, la anterior no terminó (proceso muerto, contenedor reiniciado) y el lote se marca `INTERRUPTED`. No se reclasifica sola en bucle.
   - **Lote fallido:** sigue en `READING`, con `classification_failed_at` y `classification_failure` (`OUT_OF_MEMORY`, `INTERRUPTED` o `ERROR`). La clasificación lo salta hasta que el administrador pulsa «Reintentar» (`POST …/batches/{id}/classification/retry`), que borra el fallo. Sin estado nuevo: el índice de «un lote activo por empresa» sigue igual.
   - **Migración** `V36__intake_classification_failure.sql`. V35 es de OAuth (albercv/odin#51): hay que unir #51 antes que esta feature.
2. **Memoria acotada, mismas propuestas.**
   - **Pasada 1, propuestas.** Por tandas de 100 documentos (`seq`, por clave):
     - propuestas de proyecto y de ficha, y tipo, guardados por tanda;
     - por documento solo se retiene su proyecto único, si es ficha de caso, su firma MinHash (64 `long`) y sus números de póliza (propio y sustituido).
   - **Pasada 2, enlaces de caso.** Otra vez por tandas: cada documento se mira contra las fichas de su proyecto.
   - **Pasada 3, duplicados.**
     - Por proyecto, las parejas candidatas de LSH y de citas; mismas reglas que hoy.
     - Se comparan por tandas de parejas: solo se cargan los textos de los documentos de esas parejas, como mucho 100 a la vez.
     - Las tejas pasan a un `long[]` ordenado del mismo `hash64` (SHA-256): la firma MinHash es idéntica, y el Jaccard es exacto salvo colisión de 64 bits.
   - **Orden:** el de `seq`, como hoy. El primero que gana en `addCitations` no cambia.
   - **Reanudar:** las propuestas ya guardadas no se repiten (clave única y `ON CONFLICT DO NOTHING`). Los documentos con propuestas no se vuelven a proponer, como hoy.
3. **Progreso visible.**
   - En memoria (`ClassificationProgress`): etapa (`PROPOSALS`, `CASE_LINKS` o `DUPLICATES`), hechos y total, en la vista del lote y en el panel.
   - Sin tiempo restante. Tras un reinicio no hay progreso, y la marca de inicio lo convierte en `INTERRUPTED`.
4. **Medición** en una pila desechable con el archivo ficticio:
   - memoria y tiempo por cada mil documentos, con `-Xmx1g`;
   - las propuestas comparadas sobre la misma copia de la base: código viejo con `-Xmx2g` y nuevo con `-Xmx1g`.
   - El peor caso, sin ningún proyecto confirmado (todo en el grupo `""`), también se mide.

## Fuera de alcance

- **Reglas de propuesta y D-129:** sin cambios.
- **Descubrir candidatos** (`intakeTexts`) también carga todos los textos, pero no es la clasificación. Queda anotado.
- **Clasificar sin esperar a los escaneos:** es el encargo 39.
