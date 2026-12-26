# Petal Quest | Parking lot y planificación de sprint

[Abrir el tablero visual](Parking-Lot.html)

4 en validación · 34 archivados · Próximo ID **PQ-039**

## [PQ-038 — Nuevos temas de color](Parking-Lot.html#pq-038)

**v3.11 · En validación · Teen y Parent · Configuración → Appearance**

Ambas apps incluyen estos nueve temas en modo claro y oscuro. Las muestras representan las paletas de referencia. Los fondos y tarjetas ajustan la intensidad para facilitar la lectura.

| Tema | Referencia |
|---|---|
| Digg | 1000541938.jpg |
| Electric Dream | 1000541937.jpg |
| Cherry Cola | 1000541936.jpg |
| Sand | 1000541933.jpg |
| Volcanic | 1000541934.jpg |
| Glacier | 1000541928.jpg |
| Nebula | 1000541929.jpg |
| Crimson | 1000541930.jpg |
| Sorbet | 1000541931.jpg |

**Criterios de aceptación**

- Mostrar cada tema con su nombre y una muestra de su degradado.
- Aplicar la paleta a fondos, tarjetas y navegación Liquid Glass en modo claro y oscuro.
- Mantener legibles los textos, iconos y estados de las acciones.
- Conservar los temas existentes y la selección de cada dispositivo al actualizar y reabrir la app.

## [PQ-035 — Desbloqueo anticipado del teléfono](Parking-Lot.html#pq-035)

**v3.7 · En validación · Parent → Rewards → Current privileges · Android y Supabase**

Parent podrá desbloquear el privilegio del teléfono antes de completar los siete días consecutivos de buena actitud. La regla de siete días se mantiene como referencia.

**Ejemplo del aviso con tres días pendientes**

> **Unlock phone early?**
>
> 3 more days of good attitude are needed to reach 7 consecutive days. Unlock the phone now?
>
> Cancel · Unlock now

**Criterios de aceptación**

- Permitir que Parent toque Phone Locked aunque falten entre 1 y 7 días. Mostrar los días restantes que informa el servicio, con el singular o plural correcto.
- Cancelar, cerrar el aviso o volver atrás conserva Phone Locked. Confirmar con Unlock now cambia el estado a Phone Unlocked cuando el servidor lo acepta.
- Si ya se cumplieron los 7 días, mantener la confirmación habitual sin advertencia de desbloqueo anticipado.
- Validar en el servidor el rol Parent y el estado vigente. Si otro teléfono cambió el estado o el contador, actualizar la vista antes de volver a confirmar.
- Sincronizar el cambio con Teen sin modificar la racha de actitud, las monedas congeladas ni los demás privilegios.

**Nota técnica** — Actualizar también la función `set_phone_access` de Supabase. Actualmente rechaza el desbloqueo si quedan días pendientes.

## [PQ-036 — Distinguir los privilegios inactivos de los activos](Parking-Lot.html#pq-036)

**v3.7 · En validación · Parent → Rewards → Current privileges · Diseño visual**

El brillo y la saturación de las tarjetas son tan parecidos que hay que leer cada etiqueta para identificar los privilegios activos.

**Criterios de aceptación**

- Reducir ligeramente el brillo y la saturación del fondo, el borde y los reflejos de las tarjetas Inactive. Conservar el degradado en toda la superficie.
- Mantener la apariencia actual de las tarjetas Active. Conservar las etiquetas Active e Inactive y el contraste del texto en todos los temas, en modo claro y oscuro.
- Mantener las dos columnas, el tamaño y la posición de las tarjetas. Las inactivas siguen respondiendo al toque para recuperar el privilegio.
- Comprobar una cuadrícula con ambos estados y el cambio visual al activar o desactivar un privilegio. Mantener intactos Phone Locked, los canjes y las reglas de acceso.

## [PQ-037 — Detalle de deducciones por día](Parking-Lot.html#pq-037)

**v3.7 · En validación · Parent · Review y Results & History**

En Review se ve cuántos puntos se descontaron, pero cuesta identificar qué ocurrió y cuándo. En Results & History falta el nombre de la deducción.

**Ejemplo del desglose · 9 puntos descontados**

| Deducción | Puntos | Hora local |
|---|---:|---:|
| Dirty lunchbag | −5 | 5:42 PM |
| Shower items forgotten | −4 | 4:35 PM |

**Criterios de aceptación**

- En Review, mostrar en Deductions el total de puntos descontados del día seleccionado. Al tocar la tarjeta, abrir un diálogo con el desglose.
- Mostrar cada deducción por separado con su nombre, los puntos restados y la hora de registro en Costa Rica (por ejemplo, 4:35 PM). Usar la hora del registro original, incluso si se revisa otro día.
- En Results & History, mostrar el mismo detalle directamente bajo Deductions, agrupado por fecha si se consulta más de un día.
- Ordenar de más reciente a más antigua, conservar las entradas repetidas y permitir desplazarse por listas largas.
- Identificar las deducciones revertidas con Reversed y excluirlas del total. Si no hay registros, mostrar 0 y el mensaje “No deductions for this day.” al tocar la tarjeta.
- Verificar que el total coincida en ambas pantallas. Consultar o cerrar el detalle no modifica el puntaje, los XP ni las monedas.

<details><summary>Archivo · PQ-032 a PQ-034 · v3.6</summary>

Publicados en v3.6. Pruebas en teléfonos pendientes de confirmación.

## [PQ-032 — Crear un ciclo desde Parent](Parking-Lot.html#pq-032)

**v3.6 · Archivado · Parent · Family Info → Health & Care**

Parent puede editar ciclos compartidos, pero necesita poder registrar uno desde cero sin tener a mano el teléfono de Teen.

**Criterios de aceptación**

- Colocar Create new cycle justo debajo de Cycle History. Abrir un formulario con Starting date y un selector de fecha.
- Permitir elegir Ongoing o indicar End date con otro selector. Un ciclo en curso se guarda sin fecha final.
- Bloquear fechas futuras, rangos invertidos y superposiciones. Cancelar no crea registros. Guardar dos veces no duplica el ciclo.
- Mostrar la confirmación y actualizar historial y calendario. Al sincronizar, Teen conserva el mismo registro y recalcula la estimación.
- Respetar el acceso familiar, el consentimiento para compartir fechas y la pausa de Phone Locked. Las notas privadas permanecen en Teen.

## [PQ-033 — Compactar el selector de mes](Parking-Lot.html#pq-033)

**v3.6 · Archivado · Parent · Health & Care · Calendario**

La tarjeta de mes y año ocupa demasiado espacio vertical y desplaza el calendario hacia abajo.

**Criterios de aceptación**

- Centrar el mes y el año en la parte superior. Mantener Previous month a la izquierda y Next month a la derecha debajo del título.
- Reducir el espacio vertical sobrante sin recortar etiquetas ni reducir las áreas táctiles. Mantener la alineación de las siete columnas.
- Tocar el título abre el selector de mes y año. Las flechas deben cambiar de año al cruzar diciembre o enero.
- Comprobar pantallas pequeñas, letra grande y todos los temas. Conservar las marcas de fechas registradas y estimadas.

## [PQ-034 — Habilitar capturas y grabación de pantalla](Parking-Lot.html#pq-034)

**v3.6 · Archivado · Parent y Teen · Configuración · Privacidad**

El bloqueo de capturas impide documentar errores o compartir una pantalla durante las pruebas.

**Criterios de aceptación**

- Agregar en la configuración de cada app una opción para permitir capturas y grabaciones con las herramientas de Android.
- Comenzar con el permiso desactivado y advertir antes de activarlo que una grabación puede incluir información privada.
- Aplicar la elección solo a esa app en ese dispositivo. Al desactivarla, volver a proteger las pantallas y diálogos de la app.
- Mantener el desbloqueo de Cycle y respetar las restricciones del sistema. Probar capturas y grabación con datos ficticios en ambas apps.

</details>

<details><summary>Archivo · PQ-028 a PQ-031 · v3.5 y v3.5.1</summary>

Pruebas locales aprobadas. Validación en teléfonos pendiente de confirmación.

## [PQ-028 — Canje de rewards congelados desde Parent](Parking-Lot.html#pq-028)

**Archivado · v3.5 · Parent · Rewards · Android y Supabase**

Parent debe poder consultar el catálogo completo y canjear premios directamente, incluso cuando las monedas están congeladas por actitud. La prioridad es Manual reward.

**Aviso de ejemplo**

> Rewards are frozen due to attitude. You need 3 more days of good attitude to unlock them. Continue with this redemption?

**Criterios de aceptación**

- Mostrar todos los premios y su costo, incluidos los que exceden el saldo. Permitir a Parent iniciar el canje sin una solicitud previa de Teen.
- Durante el bloqueo, mostrar la etiqueta «Frozen» en cada premio afectado, incluido Manual reward. La textura de hielo debe conservar el contraste y permitir el toque.
- Antes de confirmar un canje congelado, indicar el motivo, los días de buena actitud que faltan y el importe. Usar el contador del servicio y distinguir el singular del plural.
- Cancelar deja el saldo y el historial intactos. Continuar autoriza solo ese canje. Conservar el bloqueo y la racha de actitud de Teen.
- Validar en el servidor el rol Parent, la familia, el saldo y el precio o importe manual. Rechazar importes inválidos y evitar cobros duplicados. Registrar el canje y la excepción sin afectar XP.
- Sin bloqueo, conservar el flujo habitual. Comprobar catálogo, solicitudes pendientes y canje manual con y sin bloqueo en ambas apps.

## [PQ-029 — Historial y edición de ciclos en Teen](Parking-Lot.html#pq-029)

**Archivado · v3.5 · Teen · Cycle → Cycle History**

El editor depende de seleccionar una fecha del período en el calendario. Falta un acceso visible al historial después de desbloquear Cycle.

**Criterios de aceptación**

- Agregar el botón Cycle History. Mostrar una tarjeta por ciclo, del más reciente al más antiguo, con fecha de inicio como título, fecha final o estado Ongoing.
- Usar el formato «Lunes 17 de Agosto, 2026» con el día de la semana real. Al tocar la tarjeta abrir dos selectores de fecha precargados y permitir indicar si continúa en curso.
- Guardar modifica el mismo registro. Si cambia el inicio, actualizar automáticamente el título, el orden y las marcas del calendario. Si cambia solo el fin, conservar el título.
- Cancelar conserva las fechas originales. Validar fechas invertidas, rangos superpuestos y duplicados antes de guardar. Respetar la pausa por Phone Locked.
- Conservar notas y entradas diarias. Recalcular la estimación en Teen al guardar y compartir la actualización solo si está habilitada la sincronización familiar.

## [PQ-030 — Editar fechas compartidas desde Parent](Parking-Lot.html#pq-030)

**Archivado · v3.5 · Parent · Family → Family Info → Health & Care → Cycle History**

Parent necesita corregir las fechas de cada ciclo compartido desde su propio teléfono.

**Criterios de aceptación**

- Reutilizar las tarjetas, títulos dinámicos y selectores de PQ-029. Ambos padres autorizados podrán editar inicio y fin de los ciclos compartidos.
- Limitar la edición a fechas y estado en curso. No mostrar ni modificar notas privadas, síntomas u otras entradas del diario. Validar familia, rol y acceso vigente al guardar.
- Sincronizar la corrección en ambos sentidos con un identificador estable. Al reconectar Teen, impedir que una copia local anterior sobrescriba el cambio de Parent.
- Si dos teléfonos editan el mismo ciclo, avisar del conflicto y mostrar las fechas vigentes antes de confirmar otra modificación. Cancelar no cambia el registro.
- Actualizar calendarios e historial de ambas apps. Teen sigue calculando la estimación. Si está pendiente de actualización, indicarlo en Parent. Probar con rangos ficticios y sin conexión.

## [PQ-031 — Notificaciones descriptivas de actividad familiar](Parking-Lot.html#pq-031)

**Archivado · v3.5 · Parent y Teen · Notificaciones**

Reemplazar el mensaje genérico “Open Petal Quest to see a family update.” por un aviso que explique qué ocurrió y qué hacer a continuación. Mantener intactos Morning Check, Afternoon Check y Evening Check.

| App | Evento | Ejemplo propuesto | Destino |
|---|---|---|---|
| Parent | Envío | Natalie submitted a task. Please review it. | Review |
| Parent | Reenvío | Natalie resubmitted a task. Please review it again. | Review |
| Parent | Premio | Natalie requested a reward. Review the request. | Rewards |
| Parent | Logro | Natalie submitted an achievement for review. | Rewards |
| Parent | Privilegio | Natalie requested a privilege. Review the request. | Rewards |
| Parent | Escolar | Natalie added a school reminder. | Reminders |
| Parent | Personal | Natalie added a personal reminder. | Reminders |
| Teen | Aprobación | Your quest was approved! | Quests |
| Teen | Devolución | A quest was returned. Check the feedback and try again. | Quests |
| Teen | Resultado | Your daily result is ready. See how you did. | History Review |

**Criterios de aceptación**

- Usar el nombre configurado para la adolescente cuando esté disponible. Evitar nombres fijos en el código.
- Distinguir el tipo de evento y su resultado tanto en avisos inmediatos como en los recuperados. Si falta información, usar un mensaje seguro sin inventar la acción.
- Abrir la pantalla correspondiente al tocar el aviso. Conservar destinatarios, frecuencia, agrupación, icono de loto y protección contra duplicados.
- Mantener la privacidad en la pantalla bloqueada. No mostrar notas, títulos privados ni datos de salud. Conservar el flujo separado de alertas de dolor.
- Verificar que no cambien los textos ni los horarios de los tres checks fijos ni la programación de Teen.

</details>

<details><summary>Archivo · PQ-026 y PQ-027 · v3.4</summary>

## [PQ-026 — Cambiar la paleta solo desde configuración](Parking-Lot.html#pq-026)

**Implementado en v3.4 · Teen y Parent · Encabezados y apariencia**

El selector de color ocupa espacio en la esquina superior derecha de todas las pantallas. Retirar el acceso rápido a la paleta del encabezado compartido. Mantener Appearance en la configuración de cada app.

**Criterios de aceptación**

- Parent conserva la ruta Family → Ajustes y configuración → Family Settings → Appearance.
- Teen conserva la ruta Today → Settings → Appearance. El engranaje de Settings permanece visible.
- Conservar Refresh y las demás acciones de cada pantalla. Verificar que el título use el espacio libre sin recortes.
- Conservar la paleta elegida al actualizar y al reabrir, junto con las opciones de tema claro, oscuro y del sistema.

## [PQ-027 — Organizar Family en dos grupos](Parking-Lot.html#pq-027)

**Implementado en v3.4 · Parent · Family · Navegación**

Las seis opciones actuales mezclan configuración, estadísticas e información familiar. Mostrar únicamente dos botones principales al entrar en Family. Cada botón abre su propio submenú.

**Criterios de aceptación**

- Ajustes y configuración → Family Settings, Daily Duties & Rules y Vacation Schedule, en ese orden.
- Family Info → Adventure Levels, Month to Date Stats y Health & Care, en ese orden.
- Cada opción abre su pantalla actual y conserva sus permisos. Evitar accesos duplicados en la raíz de Family.
- Conservar el retrato familiar y la barra inferior. Verificar las etiquetas con el tamaño de texto grande.

</details>

<details><summary>Archivo · PQ-021 a PQ-025 · v3.3</summary>

## [PQ-021 — Restaurar el borrado de recordatorios](Parking-Lot.html#pq-021)

**Prioridad sugerida alta · Reminders · Parent y Teen**

Al confirmar el borrado aparece “Removal was rejected. Refresh and check the reminder.” y el recordatorio sigue visible.

Comprobar en Dev la instalación de PQ-010 y revisar la respuesta del servicio, los permisos y la versión del recordatorio. Liberar la cola tras actualizar si hubo rechazo. Pendiente de diagnóstico en Dev.

- Probar cada estado en ambos roles, respetando los permisos de borrado.
- Cancelar conserva el recordatorio. OK lo elimina una sola vez y cancela sus avisos pendientes.
- Comprobar tras refrescar y reabrir. Para una repetición, conservar las demás fechas.

## [PQ-022 — Canje manual de coins](Parking-Lot.html#pq-022)

**Prioridad sugerida media · Parent · Rewards**

Parent necesita descontar un importe personalizado sin depender de un premio de precio fijo.

Una tarjeta Manual reward abre el ingreso de coins. Antes de confirmar, mostrar el importe y el saldo resultante.

- Aceptar solo enteros positivos que no excedan el saldo disponible. Respetar el bloqueo de coins.
- Validar el rol Parent y el saldo en el servidor. Evitar dobles cargos por reintento o por dos teléfonos.
- Registrar el canje, sincronizar el saldo de ambas apps y conservar el XP. Cancelar deja el saldo intacto.

## [PQ-023 — Ocultar Reward history al entrar](Parking-Lot.html#pq-023)

**Prioridad sugerida media · Parent · Rewards**

El historial ocupa espacio antes de llegar a las solicitudes que requieren atención.

Dejar visible el encabezado Reward history con un indicador de expansión.

- Iniciar cerrado al entrar en Rewards. El primer toque muestra la lista y el segundo la oculta.
- Mantener visibles las solicitudes pendientes. Conservar el orden y los datos al abrir o cerrar.
- Anunciar el estado expandido o contraído a lectores de pantalla.

## [PQ-024 — Nota opcional por decisión](Parking-Lot.html#pq-024)

**Aprobado · En validación · Parent · Rewards**

La ubicación del campo no permite identificar a qué solicitud se adjunta la nota.

El campo alimenta p_note al revisar solicitudes de recompensas y otros beneficios. Mostrarlo como campo opcional dentro de la confirmación de la solicitud elegida.

- Quitar la nota global de Rewards. Cada solicitud abre una nota vacía.
- Evitar que una nota se aplique por accidente a otra solicitud. Conservar los motivos obligatorios de cada acción.

## [PQ-025 — Eliminar el destello cuadrado de la barra Liquid Glass](Parking-Lot.html#pq-025)

**Prioridad sugerida media · Parent y Teen · Navegación**

Al tocar una pestaña aparece un rectángulo sobre la animación de la lente.

Suprimir la indicación rectangular de pulsación en la barra compartida y conservar el movimiento suave del indicador.

- Probar las cinco pestañas, toques rápidos y repetidos en ambas apps. No debe aparecer un fondo rectangular.
- Conservar el desplazamiento de la lente de 380 ms y el estado activo. Respetar la configuración de animaciones del sistema.
- Comprobar foco, anuncio de selección, áreas táctiles y texto grande. Mantener el feedback de los botones fuera de la barra.

</details>

<details><summary>Archivo · PQ-019 y PQ-020 · Incluidos en v3.2</summary>

## [PQ-019 — Fondo floral para los sprites de Natalie](Parking-Lot.html#pq-019)

**Teen y Parent · v3.1 · Pendiente de revisión visual en dispositivo**

Colocar la [acuarela transparente](PQ-019-floral.png) entre el degradado del tema y el sprite. Diseño aprobado con 30 % de opacidad, 78 % de brillo y 85 % de saturación solo para las flores.

- Conservar el degradado visible en toda la tarjeta y respetar sus esquinas.
- Mantener intactos los sprites, la legibilidad de fechas e indicadores y las dimensiones actuales.
- Validar los nueve sprites en todas las paletas y modos, incluyendo miniaturas del historial.

## [PQ-020 — Recuperar el control de teléfono](Parking-Lot.html#pq-020)

**Parent y Teen · Rewards → Current privileges · PQ-008 · v3.1 · Pendiente de verificar en Dev y dispositivo**

Parent muestra primero una tarjeta de ancho completo con interruptor y confirmación. Inicia en Phone Unlocked. Parent puede bloquear manualmente. Para desbloquear debe confirmar tras siete días consecutivos finalizados después del bloqueo con las tres actitudes aprobadas o excusadas. Teen solo consulta el estado y progreso. Conservar la pausa del ciclo en curso y la confirmación de fechas al desbloquear. Si falta el estado, mantener la tarjeta visible con opción de reintento y sin permitir cambios.

</details>

<details><summary>Archivo · PQ-001 a PQ-018 · Estado al cerrar el ciclo anterior</summary>

## v3.0 · Adventure Levels

| Ticket | App | Alcance |
|---|---|---|
| [PQ-011](Parking-Lot.html#pq-011) | Ambas | **Adventure Level** · Empezar en Level 0 sin acreditar días anteriores. Objetivo de diseño de aproximadamente un año para alcanzar Level 50. Conservar XP, monedas, historial y evolución diaria por separado. |
| [PQ-012](Parking-Lot.html#pq-012) | Ambas | **Level Quests** · Level 1 requiere aprobar Morning, Afternoon y Night Attitude Check en un mismo día. Level 2 añade un día de 90 puntos o más. Acumular días, actitudes y envíos propios. [Tabla completa](Adventure-Levels.md) |
| [PQ-013](Parking-Lot.html#pq-013) | Ambas | **Independence** · Contar una sola vez cada quest enviada por Natalie y aprobada. Una aprobación directa de Parent conserva los puntos normales y aporta cero al requisito de envíos propios. |
| [PQ-014](Parking-Lot.html#pq-014) | Ambas | **Level Down y reconquista** · Aplicar la tabla al finalizar el día. Recalcular ante correcciones sin duplicar pérdidas. Para volver a subir, repetir los requisitos normales de cada nivel perdido. Sin recuperación automática por día satisfactorio. |
| [PQ-015](Parking-Lot.html#pq-015) | Ambas | **Level Up Rewards** · Combinar coins, beneficios reales y cosméticos. Otorgar cada premio de nivel una sola vez para evitar duplicados al reconquistar. |
| [PQ-016](Parking-Lot.html#pq-016) | Teen | **Next Level** · Mostrar el diálogo en cada apertura, incluido el regreso desde segundo plano. Mostrar nivel actual, próxima meta, progreso por requisito y premio. Permitir cerrarlo y volver a consultarlo desde Home. Evitar repetirlo por refrescos de datos. |
| [PQ-017](Parking-Lot.html#pq-017) | Teen | **Rangos y cosméticos** · Insignias equipables separados de los nueve sprites diarios. |
| [PQ-018](Parking-Lot.html#pq-018) | Parent | **Historial de niveles** · Historial con nivel actual, máximo alcanzado, requisitos, pérdidas y recompensas. Parent confirma beneficios sin editar niveles. |

**Pérdidas por total diario** · 90–100 sin pérdida, 85–89 pierde 1, 75–84 pierde 2, 60–74 pierde 3, 0–59 pierde 4. Sumar 1 por actitud fallida hasta un máximo de 5 por día, con piso en Level 0. Reconquista por incremento de cada nivel con acciones nuevas.

## v2.5 · Validación

| Ticket | App | Objetivo |
|---|---|---|
| [PQ-008](Parking-Lot.html#pq-008) | Parent y Teen | Phone Locked / Phone Unlocked destacado. Siete días de buena actitud para habilitarlo. Pausar el período en curso y pedir en Teen fechas y continuidad al desbloquear. |
| [PQ-009](Parking-Lot.html#pq-009) | Parent | Carrusel → Results & History. Resumen con fecha, total, tipo de día y sellado. Tarjetas con título, puntos, estado y solo notas reales. |
| [PQ-010](Parking-Lot.html#pq-010) | Parent y Teen | Eliminar recordatorios en cualquier estado tras confirmar con OK. Cancelar alertas y sincronizar la eliminación. |

El tablero visual contiene los criterios de aceptación y ejemplos interactivos. PQ-008 comienza desbloqueado. Parent bloquea manualmente y confirma en un diálogo la recuperación tras siete días consecutivos finalizados después del bloqueo con las tres actitudes aprobadas o excusadas. El bloqueo afecta al privilegio en Petal Quest. PQ-010 conserva los permisos por rol y elimina las ocurrencias extra por fecha. Pendiente verificación en dispositivos y confirmación de los scripts pq008-phone-access.sql y pq010-delete.sql en Dev.

## Archivado en v2.4

| Ticket | Apps | Estado | Versión | Referencias |
|---|---|---|---|---|
| [PQ-007](Parking-Lot.html#pq-007) | Teen y Parent | Archivado | Implementado en v2.4 | [Ver diseño en Figma](https://www.figma.com/design/lhYYwx0daa7X0u4HdLVSmc/?node-id=21-409) · [Reproducir prototipo](https://www.figma.com/proto/lhYYwx0daa7X0u4HdLVSmc/Petal-Quest?page-id=20-710&node-id=21-409) · Selector de Ghost, Midnight Bloom, Watermelon, Obsidian Pine y Mango Tango en claro y oscuro |

Parent instalada en Samsung. Validación completa en dispositivos sin documentar.

## Entregados en v2 (3)

- **PQ-003** · Excuse en Parent Review
- **PQ-004** · Se redujeron las ganancias de coins un 18 % con los precios actuales como base
- **PQ-005** · Sprite de coins en Home de Teen y Parent

## Tickets cerrados

- **PQ-001** · Optional Labels and Quest Ordering
- **PQ-002** · Rewards & Achievements navigation
- [**PQ-006**](Parking-Lot.html#pq-006) · Degradados de tarjetas en claro y oscuro para Teen y Parent. Entrega verificada en código el 2026-12-11. [PetalDesign.kt](../core/ui/src/main/java/com/petalquest/core/ui/PetalDesign.kt) define `petalCardGradient()` y [PetalCoinBalance.kt](../core/ui/src/main/java/com/petalquest/core/ui/PetalCoinBalance.kt) lo aplica al saldo.

</details>
