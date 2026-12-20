# Petal Quest | Parking lot y planificación de sprint

[Abrir el tablero visual](Parking-Lot.html)

2 implementados en v3.4 · 25 archivados · Próximo ID **PQ-028**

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
