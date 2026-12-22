# EV Charging Station Network — project handoff

## Current state

The AOOP project (25CS2205E) is at Review 3, methodology development. The Java 17 console prototype supports PostgreSQL-backed charger discovery, reservations, charging sessions, recorded energy, receipts and the Charge Plan B recovery workflow. Review 4 is the validation stage.

- Repository — [AOOPS-EV-charging-network-](https://github.com/sashank321/AOOPS-EV-charging-network-), branch `main`.
- Review 3 implementation — [574f316](https://github.com/sashank321/AOOPS-EV-charging-network-/commit/574f3168146a822579c92289a9440766307fe2a5).
- Active Windows development checkout — `D:\College\Second Year\Second year 2nd sem\aoop\project_aoop_verified`.
- The project's local PostgreSQL data lives under that checkout's `.local-db` folder. Passwords, database files, downloaded dependencies and compiled classes are ignored by Git.

## Review materials

- [Review 1 presentation](docs/EV-Charging-Station-Network-Review-1.pptx)
- [Final Review 2 presentation](docs/EV-Charging-Station-Network-Review-2.pptx) — 14 slides with six 2026 sources, literature gaps, UML diagrams and database design.
- [Review 2 presenter guide](docs/EV-Charging-Station-Network-Review-2-Presenter-Guide.pdf) — the earlier design proposal and explanations for presentation questions. Use the current source and this handoff for implementation status.
- [Review 3 methodology](src/Review3Methodology.java) — executable scenario replay. The Review 3 presentation and final Review 4 validation report are pending.

The research report supplied during Review 2 is locally available at `D:\Telegram Desktop\II_A7_PBL_Group2.pdf` on the original Windows computer.

## Run the project

Use JDK 17 and PostgreSQL 18 on Windows. Start from the active checkout.

```powershell
powershell -NoProfile -File scripts/Start-LocalDatabase.ps1
powershell -NoProfile -File scripts/Run-DatabaseDemo.ps1
powershell -NoProfile -File scripts/Run-DatabaseDemo.ps1 -Workflow -ChargerId AC-01
powershell -NoProfile -File scripts/Run-DatabaseDemo.ps1 -Recovery
```

The start script initializes or restarts the isolated database `aoop_ev` on `127.0.0.1:55432`, applies the schema and seeds four demo ports. The Java runner checks the PostgreSQL JDBC driver and reads the locally generated database password. The normal workflow reserves a short interval and the recovery demo saves a future backup slot. Immediate repeated runs may encounter those reservations. Allow time for the slot to end or use another eligible demo port where the runner supports it.

The independent methodology replay requires Java only.

```powershell
javac -d out -sourcepath src src/Review3Methodology.java
java -cp out Review3Methodology
```

## Implementation map

| Code | Responsibility |
| --- | --- |
| `ChargingStation`, `Charger`, `ChargingSession` | In-memory model and starter console demo |
| `TimeSlot`, `ChargeGoal`, `SessionSummary`, `ChargingReceipt`, `BackupOffer` | Java records that carry validated values and immutable results |
| `Tariff`, `FlatTariff` | Interchangeable pricing rule with money calculated in integer paise |
| `PgDatabase` | JDBC connections, transaction commit and rollback |
| `PgStationCatalog`, `PgReservations`, `PgSessions`, `PgBilling` | Catalog, booking, meter lifecycle and persisted receipts |
| `PgRecovery` | Fault closure, receipt and recovery case persistence, offer search and transactional backup confirmation |
| `RecoveryPlanner` | Shared calculation for the earliest free charging interval, required charging duration and deadline filtering |
| `BackupOffer.EARLIEST_FINISH`, `BackupOffer.LOWEST_ON_TIME_PRICE` | Two interchangeable comparator strategies that order eligible offers |
| `RecoveryDemo`, `DatabaseWorkflowDemo`, `Review3Methodology` | Runnable workflow checks and the methodology replay |

### Charge Plan B

1. A driver reserves a compatible charger with an energy goal, departure time and booked price.
2. An interruption closes the session using the last recorded cumulative Wh. The same transaction saves the partial receipt and a recovery case when energy remains.
3. The planner estimates each eligible port's earliest free slot using effective power, supplied travel time and existing bookings. Both ranking strategies consider slots that finish by departure.
4. After the driver selects an offer, confirmation rechecks the port, price and time window. A database transaction saves the replacement reservation and links it to the case.
5. The transaction and uniqueness constraints protect against concurrent confirmation, repeated fault requests and overlapping bookings.

### PostgreSQL schema

Refer to [db/schema.sql](db/schema.sql) and [db/seed.sql](db/seed.sql) for authoritative definitions.

| Table | Data and constraint |
| --- | --- |
| `stations` | Charging site |
| `chargers` | Port, type, site, availability, effective power and rate |
| `reservations` | Driver, port, time, cancellation and optional charging goal. A range exclusion constraint prevents overlapping active bookings |
| `charging_sessions` | Session lifecycle, cumulative Wh and interruption flag. One active session per port |
| `charging_receipts` | One recorded amount in paise per session |
| `recovery_cases` | One case per source session, remaining Wh and optional unique replacement reservation |

The initial recovery flow supports one replacement booking per source session. Charger type provides a simplified compatibility rule and the planner uses constant effective power.

## Verified results

The handoff checks compiled all Java files with `javac -Xlint:all`, applied the PostgreSQL schema, verified all six tables, ran normal charging and ran the recovery demo. The methodology replay also completed successfully.

- Normal workflow delivered 12 kWh and stored a Rs 216 receipt.
- Recovery workflow closed at 5 kWh, stored a Rs 90 receipt and confirmed a backup for 7 kWh at an estimated Rs 126.
- The recovery demo verified ownership, rejection of decreasing and late readings, repeat fault handling, no on-time offer, stale availability, refreshed slot search, simultaneous confirmation retries and prevention of overlapping bookings.

The Review 3 replay uses the same six synthetic scenarios for each policy, with 7 kWh remaining, five minutes of travel time and constant effective power.

| Policy | Targets met | Mean shortfall at departure |
| --- | ---: | ---: |
| Manual first-listed charger | 2/6 | 3111.3 Wh |
| Earliest on-time finish | 4/6 | 2333.3 Wh |
| Lowest on-time price | 4/6 | 2333.3 Wh |

These are illustrative simulation results. The manual baseline chooses the first listed compatible online port and its next full-length slot. Its energy delivered by departure may be partial. The assisted policies return no offer when full completion is infeasible. The scenario set is too small to establish general effectiveness.

## Remaining work for Review 4

- Expand the reproducible scenario set across energy targets, departure times, travel delays, charger types, power, prices and occupied intervals.
- Define the manual baseline and feasible recovery policy for cases where only partial charging by departure is possible. Record target completion rate, shortfall, estimated cost and time to confirmed booking, including unsuccessful cases.
- Exercise competing confirmations from separate recovery cases, database restart and retry behavior, and additional boundary cases. Collect actual transaction timing with repeatable inputs.
- Present the measured simulation results and limitations in the validation report and Review 4 slides.

Live OCPP integration, real payment processing, grid permits, a deployed UI, multiple recovery attempts and live charging behavior remain proposed capabilities. The current implementation uses simulated fault events and meter updates.

Keep the code aligned with the AOOP handout's focus on object invariants, contracts, interchangeable policies, idempotency and concurrency. Build on the existing Java and PostgreSQL classes when extending the project.
