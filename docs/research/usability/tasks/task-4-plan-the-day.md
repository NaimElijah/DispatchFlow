# Task 4: Plan the day

| | |
|---|---|
| Use case | [UC-06], through [FR-15] (a plan for a date), [FR-16] (a solve in the background), [FR-17] (routes that pass the validator), [FR-18] and [FR-144] (dropped orders, with the fact behind each) and [FR-24] (routes on a map) |
| Screens | The planning screen: solving and its progress ([#225][I-225]), each route's stop list ([#233][I-233]), the dropped orders ([#234][I-234]), and the layout around the map ([#235][I-235]) |
| Time cap | 10 minutes, the solve's own limit included |

How a session runs, the hints and the measures are in the [study plan](../study-plan.md).

## Starting state

Task 3 is done. Tomorrow holds the demo day's orders, the new customer's order, the fleet and the
roster ([#179][I-179], [#222][I-222]), and has no plan yet. The browser shows the screen where task 3
ended.

## The goal, read aloud

> Now plan tomorrow's deliveries with DispatchFlow. When the plan is ready, tell me how many vehicles
> go out tomorrow, whether any order is left out and why, and when the delivery to the customer on
> this card is planned to arrive. Then show me their route on the map.

> עכשיו תכננו בעזרת DispatchFlow את המשלוחים של מחר. כשהתוכנית מוכנה, ספרו לי כמה רכבים יוצאים מחר,
> האם הזמנה כלשהי נשארת בחוץ ולמה, ומתי המשלוח ללקוח שבכרטיס אמור להגיע. אחר כך הראו לי את המסלול שלו
> על המפה.

## The card

| Detail | Value |
|---|---|
| The customer whose delivery to look up | A customer of the demo day who is served on a route, chosen at the dry run |

## Success criterion

When the participant says they are done, the facilitator checks that all of these hold:
- a solve ran for tomorrow, and the plan is ready;
- the participant says how many vehicles go out. [#222][I-222] tunes the demo day to give five
  routes;
- they name the order that was left out and say why, in their own words: too heavy for every
  vehicle. #222 tunes exactly one drop, for capacity;
- they read the card's customer's planned arrival time as the stop list shows it;
- they point to that customer's route on the map.

## Screens to find from the menu

The observer sheet records, for each one: where the participant looked first, each wrong place they
tried, in order, and whether they found it unaided.

- the planning screen, and on it the solve control;
- the list of dropped orders;
- the stop list of the route that serves the card's customer.

**If the solve fails,** the screen shows its reason ([#225][I-225]). Record the reason, and let the
participant solve once more. If it fails again, end the task. In the results it counts as a
DispatchFlow failure, not the participant's.

## If the task isn't finished

Task 4 is the last task of round 1, so nothing waits on its end state. If the stretch step to publish
the plan is built ([#236][I-236]) and added at the dry run, the facilitator first solves tomorrow with
the default limit, so that the step starts from a ready plan.

## Observer sheet

Filled in from the recording after the session, one copy for each participant. A filled sheet stays
with the recording, outside the repository, and is deleted with it ([study plan
§10](../study-plan.md#10-data-handling)).

| Participant | Success (unaided, assisted, failed) | Time (mm:ss) | Highest hint step | Errors | Vehicles said | Drop and reason said | Arrival time read | Route shown on the map |
|---|---|---|---|---|---|---|---|---|
| P_ | | | | | | | | |

| Screen | Looked first | Wrong places, in order | Found unaided |
|---|---|---|---|
| Planning screen and the solve control | | | |
| Dropped orders | | | |
| The customer's stop list | | | |

| Minute | What the participant said or did |
|---|---|
| | |

[UC-06]: ../../../requirements/use-cases.md#uc-06-plan-the-day
[FR-15]: ../../../requirements/requirements.md#daily-planning
[FR-16]: ../../../requirements/requirements.md#daily-planning
[FR-17]: ../../../requirements/requirements.md#daily-planning
[FR-18]: ../../../requirements/requirements.md#daily-planning
[FR-24]: ../../../requirements/requirements.md#dispatcher-views
[FR-144]: ../../../requirements/requirements.md#daily-planning
[I-179]: https://github.com/NaimElijah/DispatchFlow/issues/179
[I-222]: https://github.com/NaimElijah/DispatchFlow/issues/222
[I-225]: https://github.com/NaimElijah/DispatchFlow/issues/225
[I-233]: https://github.com/NaimElijah/DispatchFlow/issues/233
[I-234]: https://github.com/NaimElijah/DispatchFlow/issues/234
[I-235]: https://github.com/NaimElijah/DispatchFlow/issues/235
[I-236]: https://github.com/NaimElijah/DispatchFlow/issues/236
