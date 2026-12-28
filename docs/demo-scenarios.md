# ClassShift demonstration scenarios

Load the [optional seed](../README.md#schema-and-demo-data) first. These are
expected outcomes based on the weekly data and Java rules. The PostgreSQL integration tests use an isolated copy of the seed to generate
alternatives, approve a cancellation with compaction and verify the resulting
timetable and notifications.

## Setup

Choose the next Monday on or after today in the application's local time zone.
For a Java date use `LocalDate.now(clock).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))`.
Use the following day for Tuesday. For independent runs choose a week with no
other absences or approved changes affecting the example.

Register an absence for **DEMO_T_MATH** on that Monday for periods **3–4 only**.
Select the affected lesson `DEMO_11A_1_MATH` (11А, room 202). Assign its priority
for this occurrence explicitly. Generate all alternatives before approving any.
The seed contains no dated absences, proposals or notifications.

| Scenario | Conditions and expected outcome |
| --- | --- |
| Substitution | `DEMO_T_BG` teaches 11Б in periods 1–2 and is free and working in 3–4. The substitute can cover both periods in room 202. |
| Working hours block | `DEMO_T_ART` is free in periods 3–4 but works only 5–6 Monday through Thursday. Friday is explicitly empty. This teacher cannot cover the lesson. |
| Same-day swap | Exchange mathematics with `DEMO_11A_1_EN` (Monday 1–2). Mathematics moves to 1–2 and English to 3–4. Both retain their rooms. |
| Cross-date swap | Exchange mathematics with `DEMO_11A_2_BG` (Tuesday 1–2). Mathematics moves to Tuesday 1–2 and Bulgarian to Monday 3–4. |
| Cancellation | Set OPTIONAL. Cancelling only mathematics leaves two internal gaps. REQUIRED rules out all cancellation variants. |
| Earlier dismissal | Cancel mathematics and move `DEMO_11A_1_CS` from 5–6 to 3–4. The class finishes after period 4. |
| Later arrival | Cancel mathematics and move `DEMO_11A_1_EN` from 1–2 to 3–4. The class starts at period 3. |
| Notifications | Approve one valid proposal. Expect one PENDING notification per student in `DEMO_11A` (five in total), including both changes when applicable. No student in `DEMO_11B` is affected. |

Approving one alternative changes the effective timetable. Use another upcoming
week for the next approval. Notifications are generated locally without email delivery.
