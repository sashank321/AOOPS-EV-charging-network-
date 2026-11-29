# EV Charging Station Network

An Advanced Object Oriented Programming (25CS2205E) project proposal for a Java 17 EV charging platform. A driver can find a compatible charger, reserve a time slot, track energy during a session, and get a bill for the energy delivered and any applicable idle time.

## Presentation

[Download the Review 1 PowerPoint](docs/EV-Charging-Station-Network-Review-1.pptx?raw=true)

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

This creates a separate database named `aoop_ev` at `127.0.0.1:55432` and seeds one station with three demo chargers. Its data and generated password stay in the ignored `.local-db` directory. Use `-PostgresBin` to point to a different PostgreSQL installation.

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

## Proposed prototype

| Scenario | Planned behavior |
| --- | --- |
| Two drivers request the same slot | A database transaction locks the charger while checking for overlaps and saving the booking. Only one request gets the slot. |
| A charger disconnects mid-session | The system records an interruption and creates one partial invoice using the last verified energy reading. |
| A site reaches its fast-charging limit | The system checks and claims a shared permit before a fast-charging session starts. A fourth session waits in the demo scenario. |
| A device or payment service retries a request | The system recognizes the repeated request and avoids duplicate invoices or charges. |

## Java design

- **Records and encapsulation** model values such as `TimeSlot` and `Energy` and enforce rules such as nondecreasing energy readings.
- **Sealed types** define the supported AC and DC fast charger types.
- **State, Strategy, Observer, and Adapter** organize the session lifecycle, tariff selection, driver alerts, and messages from the charger simulator.
- **Concurrency tests** use `ExecutorService` to send simultaneous booking or charging requests and verify that limits are enforced.

The starter runs in memory with Java 17. The proposed full prototype adds Spring Boot, PostgreSQL, Maven, JUnit, and simulated charger and payment integrations.
