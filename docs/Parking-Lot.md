# Petal Quest | Parking lot y planificación de sprint

[Abrir el tablero visual](Parking-Lot.html)

Tres tickets de v2.5 en validación y ocho implementados en v3.0 pendientes de validación. Próximo ID **PQ-019**.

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
