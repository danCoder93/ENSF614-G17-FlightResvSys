# Demo data and scenarios

## Purpose

The standalone application installs a connected global flight dataset on first database migration so instructors can evaluate flight search and related workflows without entering all reference data first. Each installation still has its own local SQLite database.

The flight dataset is realistic in geography and shape, but it is not a live timetable or a copy of passenger records. Airport and airline identities are real. Flight instances, prices, aircraft registrations, and users are synthetic. Airline-to-route assignments are illustrative and must not be presented as current service.

## Lifecycle

The baseline is installed by the versioned Flyway migration [V2__seed_global_baseline_flight_data.sql](../../resources/db/migration/V2__seed_global_baseline_flight_data.sql). It runs once on each database that reaches V2.

> Seeding runs once. Subsequent startup does not restore, refresh, or overwrite records. After insertion, seeded records follow the same application rules as other records.

An application feature may edit, retire, disable, or remove a seeded record when its normal rules permit. The migration does not restore that record on a later launch. Future migration files must not edit this applied migration.

## Dataset manifest

V2 contains 41 airports, 21 airlines, 27 route-pair aircraft, 54 directional routes, and 54 representative flights. It also seeds 5 demo accounts, 3 customer profiles, 3 reservations, 5 reservation revisions, and 3 simulated payment attempts. Each route pair has one synthetic aircraft and one scheduled departure in each direction.

The subsequent V3 access migration replaces generic login addresses for the original five accounts with realistic fictional identities, adds customer profiles for the two original staff accounts, creates staff identities, and adds five more personas. A fresh current database therefore has 10 accounts and 10 customer profiles, including 6 customer-role accounts and 4 staff profiles; account IDs, credentials, and existing bookings remain unchanged.

The 20 core airports are selected by ACI World's 2025 annual total passenger traffic ranking. Additional airports are route endpoints required by the selected high-volume corridors.

| Rank | Airport | Code |
| ---: | --- | --- |
| 1 | Hartsfield-Jackson Atlanta International | ATL |
| 2 | Dubai International | DXB |
| 3 | Tokyo Haneda | HND |
| 4 | Dallas/Fort Worth International | DFW |
| 5 | Shanghai Pudong International | PVG |
| 6 | Chicago O'Hare International | ORD |
| 7 | London Heathrow | LHR |
| 8 | Istanbul | IST |
| 9 | Guangzhou Baiyun International | CAN |
| 10 | Denver International | DEN |
| 11 | Indira Gandhi International, Delhi | DEL |
| 12 | Incheon International | ICN |
| 13 | Los Angeles International | LAX |
| 14 | Paris Charles de Gaulle | CDG |
| 15 | Beijing Capital International | PEK |
| 16 | Singapore Changi | SIN |
| 17 | Amsterdam Schiphol | AMS |
| 18 | Adolfo Suárez Madrid-Barajas | MAD |
| 19 | Shenzhen Bao'an International | SZX |
| 20 | Kuala Lumpur International | KUL |

Additional endpoints are CJU, GMP, CTS, FUK, HAN, SGN, JED, RUH, BCN, PMI, BOG, MDE, YVR, YYZ, JFK, LGA, SFO, PHX, SHA, TPE, and HKG.

### Route selection

Route rankings are separate from airport rankings. The selected corridors use OAG's 2025 published route analysis where available, plus a small set of hub-to-hub links so all 20 core airports participate in the dataset.

| Basis | Selected airport pairs |
| --- | --- |
| OAG global and regional high-volume examples | CJU–GMP, CTS–HND, FUK–HND, HAN–SGN, JED–RUH, BCN–PMI, BOG–MDE, YVR–YYZ, HKG–TPE |
| OAG U.S. domestic examples | JFK–LAX, LGA–ORD, LAX–SFO, DEN–PHX |
| OAG China domestic example | PEK–SHA |
| Additional hub connectors | ATL–DFW, DXB–LHR, HND–PVG, PVG–CAN, ORD–DEN, LHR–CDG, IST–DXB, CAN–PEK, DEL–DXB, ICN–HND, SIN–KUL, AMS–MAD, SZX–PVG |

Both directions are represented as separate route records. The list is intentionally a curated evaluation network; it is not every route served by these airports.

Airlines are selected as carriers for this connected route network, not as an independent ranking of the world's airlines. Aircraft model and capacity combinations are representative configurations; seating varies by operator and cabin layout. The seed uses one fictional registration per route pair and assigns the same aircraft to its outbound and return examples.

## Schedule and fares

All seeded departure timestamps are on **2026-12-15 UTC**. Search interprets the date in the origin airport's local time zone.

Dates are deliberately fixed so all installations receive the same records. After those dates pass, the flights remain in the database as historical records. There is no automatic date shifting or schedule replenishment.

Fares are synthetic and stored as integer currency minor units using an ISO 4217 code. They are sample values, not historical or current quotes. Route distances are approximate great-circle values rounded for demonstration.

Airport time zones use IANA zone IDs. Local times should be derived from UTC instants and the origin or destination airport's zone; the migration does not store ambiguous local timestamps.

## Demo accounts and booking scenarios

V2 creates three fictional customer accounts with linked profiles, one flight-agent account, and one administrator account. V3 replaces the original generic demo names and emails with fictional personas and adds five more: three customers, one flight agent, and one administrator. All account emails use the reserved .test domain, profiles contain no real contact details, and bookings contain no card numbers or other payment credentials.

| Persona | Role | Email | Public demo password |
| --- | --- | --- | --- |
| Avery Morgan | Customer | avery.morgan@flight-resv.test | Demo-Customer-01-2026! |
| Sam Rivera | Customer | sam.rivera@flight-resv.test | Demo-Customer-02-2026! |
| Jordan Kim | Customer | jordan.kim@flight-resv.test | Demo-Customer-03-2026! |
| Taylor Brooks | Flight agent | taylor.brooks@flight-resv.test | Demo-Agent-2026! |
| Alex Chen | System administrator | alex.chen@flight-resv.test | Demo-Admin-2026! |
| Maya Patel | Customer | maya.patel@flight-resv.test | Demo-Customer-04-2026! |
| Luca Moretti | Customer | luca.moretti@flight-resv.test | Demo-Customer-05-2026! |
| Nia Okafor | Customer | nia.okafor@flight-resv.test | Demo-Customer-06-2026! |
| Sofia Chen | Flight agent | sofia.chen@flight-resv.test | Demo-Agent-02-2026! |
| Daniel Ibrahim | System administrator | daniel.ibrahim@flight-resv.test | Demo-Admin-02-2026! |

These credentials are intentionally public classroom fixtures for the standalone local database. They are not safe for deployment in a shared or externally accessible production environment. Sign in with them to use the current profile and customer-management screens; see [Accounts and profiles](../../README.md#accounts-and-profiles) for registration and role-specific actions.

The three reservations demonstrate distinct persisted states:

| Scenario | Customer | Route/flight | Passengers | Booking/payment state |
| --- | --- | --- | ---: | --- |
| Confirmed booking | Avery Morgan | ATL–DFW, DL1021 | 2 | Confirmed; one successful simulated payment |
| Awaiting payment | Sam Rivera | YVR–YYZ, AC112 | 1 | Pending payment; one pending attempt |
| Cancelled booking | Jordan Kim | HKG–TPE, CX450 | 1 | Cancelled after one failed attempt; agent recorded the cancellation |

Each booking has a creation revision. The confirmed and cancelled records have a second revision reflecting their final state. Payment attempts reference the revision they priced, and their amounts/currencies match those booking totals. These rows are historical examples; they are not restored if edited or deleted.

The schema stores a customer profile and a reservation passenger count; it has no individual passenger entity or per-passenger identity fields. These records therefore exercise customer and booking history, not passenger-manifest management.

The encoded `password_verifier` values use `pbkdf2-sha256$iterations$salt$derivedKey` and are supported by the implemented password adapter. See the [accounts and access design](../design/features/accounts-and-access.md#account-profile-and-session-model) for encoding parameters and credential handling. The selected PBKDF2 parameters follow the [OWASP Password Storage Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html).

V2 does not seed promotion content, monthly promotion selections, or display receipts.

## Simulated payment test cards

Sign in as Sam Rivera and choose **Pay now** on the pending booking in **My Bookings** while its flight is still upcoming and scheduled. If the seeded flight has departed and there are no upcoming flights, create one in **Manage Flights** as an administrator, then sign in as a customer and make a new booking. Use any demo cardholder name, an unexpired date in `MM/YY` format (for example, `12/30`), and security code `123`.

| Test card | Result |
| --- | --- |
| `4242 4242 4242 4242` | Approved |
| `4000 0000 0000 0002` | Declined |
| `4000 0000 0000 9995` | Declined: insufficient funds |

Try a decline before approval if you want to see both outcomes on the same booking. Both appear in **View history**. See the [payment workflow](../design/features/reservations.md#payment) for eligibility and retry rules.

## Schema notes

V1 did not give aircraft a stable natural key. V2 adds nullable, unique aircraft.registration_code; existing aircraft rows remain valid with NULL. Synthetic aircraft registrations use the DEMO- prefix and provide stable references for the paired example flights. New application-created aircraft may continue to omit this optional field unless their feature has a genuine registration value.

The shared schema remains Flyway-owned, and Hibernate schema mutation remains disabled. See the [persistence development guide](../contributing/persistence.md) for migration and mapping conventions.

## Data sources and limitations

- Airport ranking basis: [ACI World, 2025 global passenger traffic](https://aci.aero/2026/07/15/worlds-busiest-airports-atlanta-holds-asia-climbs-strong-demand-while-asia-pacific-growth-reshape-the-rankings/), published 2026-07-15.
- Airport names, codes, and IANA time-zone identifiers: [OurAirports open data](https://ourairports.com/data/), consulted 2026-11-15. OurAirports data is public domain and supplied without a guarantee of accuracy; the selected values are curated for this application.
- Route-selection basis: [OAG busiest routes of 2025](https://www.oag.com/busiest-routes-world-2025), using 2025 scheduled seat capacity and regional route summaries.
- Flight numbers, actual departure/arrival times, prices, and aircraft assignments are constructed sample data. They do not claim to reproduce an airline's published timetable.

To change the baseline, add a later versioned migration. Preserve existing application records and describe the exact changes in that migration.

---

## Related documentation

[Documentation index](../README.md) · [Accounts and access](../design/features/accounts-and-access.md) · [Data model](../design/data-model.md) · [Persistence development](../contributing/persistence.md) · [Migration catalogue](../../resources/db/migration/README.md)
