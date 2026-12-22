# EV Charging Station Network

An Advanced Object Oriented Programming (25CS2205E) project proposal for a Java 17 EV charging platform. A driver can find a compatible charger, reserve a time slot, track energy during a session, and get a bill for the energy delivered and any applicable idle time.

## Presentation

[Download the Review 1 PowerPoint](docs/EV-Charging-Station-Network-Review-1.pptx?raw=true)

[Download the final Review 2 PowerPoint](docs/EV-Charging-Station-Network-Review-2.pptx?raw=true) and [presenter guide](docs/EV-Charging-Station-Network-Review-2-Presenter-Guide.pdf).

[Project handoff](HANDOFF.md) covers the current Review 3 implementation, verified demo results and remaining validation work.

The 13-slide deck covers the problem, related research, proposed design, use cases, requirements, feasibility, and the end-to-end workflow. Slide 5 pairs findings from four research papers with the prototype's planned responses. Full citations are in the speaker notes.

## Run the Java starter

From the repository root with JDK 17 installed:

```sh
javac -d out -sourcepath src src/ChargingStationNetwork.java
java -cp out ChargingStationNetwork
```

The console demo creates a station, displays its charger states, and lists the available DC fast chargers. `ChargingStation` keeps its charger collection private and returns a read-only list. `Charger` uses its ID for equality so the station rejects duplicate IDs.

The demo also shows a single reservation on an available charger. Only its owner can cancel before charging or start a session. During a session, cumulative energy readings cannot go down. Finishing returns a session summary and makes the charger available again. The demo stores everything in memory and uses immediate reservations.

The demo prints an energy-only receipt. A `Tariff` interface lets the billing code use a different pricing rule without changing the charger. The example uses a flat rate of Rs 18 per kWh and calculates 12 kWh as Rs 216.00. It keeps the charge in paise and rounds once at the end.

## Local PostgreSQL

For local development on Windows with PostgreSQL 18 installed, run from the repository root:

```powershell
powershell -NoProfile -File scripts/Start-LocalDatabase.ps1
```

This creates a separate database named `aoop_ev` at `127.0.0.1:55432` and seeds one station with four demo chargers. Its data and generated password stay in the ignored `.local-db` directory. Use `-PostgresBin` to point to a different PostgreSQL installation. Rerunning the setup applies the recovery additions to an existing project database.

For an existing PostgreSQL development database, apply `db/schema.sql` and then `db/seed.sql`. The schema uses the `btree_gist` extension and the database owner must be able to install it. PostgreSQL rejects overlapping reservations for the same charger, allows adjacent time slots, and limits each charger to one active session.

To stop the isolated Windows database, run `& 'C:\Program Files\PostgreSQL\18\bin\pg_ctl.exe' -D .local-db/data stop -m fast` from the repository root.

To list the seeded chargers through Java and JDBC:

```powershell
powershell -NoProfile -File scripts/Run-DatabaseDemo.ps1
```

The runner verifies the pinned pgJDBC jar in `.deps`. For another development database, set `AOOP_DB_URL`, `AOOP_DB_USER`, and `AOOP_DB_PASSWORD` for the current shell.

`PgReservations` saves a driver's `TimeSlot` and returns a reservation ID. If two requests overlap on the same charger, PostgreSQL accepts only one. The reservation holder can cancel before a session starts.

`PgSessions.start` requires the reservation holder, the reserved time window, and an online charger. The database prevents another active session on that charger and blocks a second start for the same reservation.

Meter updates store cumulative watt-hours. Lower readings, updates by another driver and updates after completion are refused. Finishing returns the stored total and releases the charger from its active session; the original time slot stays on record.

Run the full database flow with `powershell -NoProfile -File scripts/Run-DatabaseDemo.ps1 -Workflow`. It stores a demo reservation, the final cumulative meter total and one receipt for 12 kWh at Rs 18/kWh. If you run it again immediately, wait for the first one-minute slot to end or use `-ChargerId AC-01`. Repeated receipt requests for the same session return the original stored amount.

The database demo uses simulated driver IDs, charger events and energy billing. Login, payment processing and grid control remain future work.

## Charge Plan B recovery demo

After starting the project database, run:

```powershell
powershell -NoProfile -File scripts/Run-DatabaseDemo.ps1 -Recovery
```

The demo reserves a charger with a 12 kWh target, saves 5 kWh, then simulates an interruption. It bills Rs 90 using the booked rate and shows a backup for the remaining 7 kWh. The demo checks that a taken slot cannot be confirmed and that two simultaneous retries return the same replacement booking.

| Table | Purpose |
| --- | --- |
| `stations` | Stores each charging site. |
| `chargers` | Stores ports, simulated availability, effective power and current rate. |
| `reservations` | Stores the driver, port and time window, plus goal and booked rate for a recovery-enabled booking. |
| `charging_sessions` | Stores verified cumulative watt-hours and the session outcome. |
| `charging_receipts` | Stores one final amount in paise per session. |
| `recovery_cases` | Links one interrupted session and its remaining energy to at most one replacement booking. |

`PgRecovery` closes the source session, stores the partial receipt and opens the case in one transaction. Its search checks the available time around existing bookings and ranks on-time offers using the supplied Java comparator. After approval, confirmation locks the case, rechecks the selected charger and saves the reservation and case link in one transaction. PostgreSQL constraints enforce one receipt and recovery case per source session and disallow overlapping slots.

The console demo uses charger type as its compatibility rule and assumes constant effective power and a supplied travel time. Live charger integration, payment processing and grid permits remain proposed.

## Review 3 methodology

Run the repeatable scenario replay with JDK 17:

```powershell
javac -d out -sourcepath src src/Review3Methodology.java
java -cp out Review3Methodology
```

`RecoveryPlanner` shares the slot calculation with the PostgreSQL recovery workflow. It finds the next full-length interval around existing bookings and rounds the charging duration up to a whole second. The earliest-finish and lowest-price policies both filter for completion by the departure deadline.

The replay uses six synthetic scenarios with 7 kWh remaining and a five-minute travel time. The manual baseline selects the first listed compatible online charger and its next full-length slot. It models a simple manual choice, with the same availability, rate and charging-power inputs as the two assisted policies. Where a manual booking finishes late, its estimated energy by departure is counted. An assisted search with no on-time offer returns no offer.

The output shows the selected port, whether the energy target is met, remaining Wh at departure, estimated minutes from fault to completion and the quoted price for the remaining energy. The aggregate compares target completion and average energy shortfall across the scenarios. The replay uses illustrative inputs and constant charging power. It does not measure real charging or human decisions.

Run the PostgreSQL recovery demo separately to check verified meter closure, price snapshots, duplicate fault and confirmation requests, and stale or overlapping slots. Review 4 can expand the scenario set and compare repeatable timing and reliability measurements.
