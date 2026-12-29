# Task 1: Set up the fleet

| | |
|---|---|
| Use case | [UC-03], through [FR-04] (depots), [FR-05] (vehicles), [FR-06] (drivers), [FR-54] (a date's drivers, shifts and vehicles) and [FR-56] (changing a record) |
| Screens | The depot form ([#207][I-207]), the vehicle form ([#217][I-217]), the driver form ([#218][I-218]), and a date's roster ([#226][I-226]) |
| Time cap | 10 minutes |

How a session runs, the hints and the measures are in the [study plan](../study-plan.md).

## Starting state

The [study plan's setup](../study-plan.md#6-the-study-laptop) is done. With the values of
[#179][I-179]'s fleet file, DispatchFlow holds:
- the depot;
- vehicles 1 to 4 and drivers 1 to 4;
- tomorrow's roster with drivers 1 to 4, each with their default vehicle and shift.

Vehicle 5 and driver 5 are not registered. The browser shows DispatchFlow's home page.

## The goal, read aloud

> The company has renamed its depot, and tomorrow a fifth vehicle starts work with its own driver.
> Using the details on this card, rename the depot, register the new vehicle and the new driver, and
> put the new driver to work tomorrow with the new vehicle.

> החברה שינתה את שם מרכז ההפצה, ומחר מתחיל לעבוד רכב חמישי עם נהג משלו. בעזרת הפרטים שבכרטיס, שנו
> את שם מרכז ההפצה, רשמו את הרכב החדש ואת הנהג החדש, ושבצו את הנהג החדש לעבודה מחר עם הרכב
> החדש.

## The card

Printed in the participant's language. The values marked *from #179* are copied from vehicle 5 and
driver 5 of #179's fleet file at the dry run.

| Detail | פרט | Value |
|---|---|---|
| The depot's new name | השם החדש של מרכז ההפצה | Negev depot / מרכז הפצה נגב |
| The vehicle's display name | שם הרכב | From #179 |
| The vehicle's licence plate | מספר הרישוי | From #179 |
| The vehicle's weight capacity, in kilograms | כושר ההעמסה במשקל, בק״ג | From #179 |
| The vehicle's volume capacity, in litres | כושר ההעמסה בנפח, בליטרים | From #179 |
| The vehicle's start and end depot | מרכז ההפצה שבו הרכב מתחיל ומסיים | The depot / מרכז ההפצה |
| The driver's name | שם הנהג | From #179 |
| The driver's contact phone | טלפון הנהג | From #179 |
| The driver's sign-in account | חשבון המשתמש של הנהג | `driver-5@dispatchflow.test`, an account the system already holds ([#181][I-181]) |
| The driver's default shift | משמרת ברירת המחדל של הנהג | From #179 |
| The driver's default vehicle | רכב ברירת המחדל של הנהג | The new vehicle / הרכב החדש |
| Tomorrow | מחר | The new driver works their default shift, with the new vehicle / הנהג החדש עובד במשמרת ברירת המחדל שלו, עם הרכב החדש |

## Success criterion

When the participant says they are done, the facilitator checks on the screens that all of these
hold:
- the depot's name is the card's new name;
- vehicle 5 and driver 5 exist, with the card's values;
- tomorrow's roster lists drivers 1 to 5, each with a shift and a vehicle, and driver 5 has vehicle 5.

The fleet then matches #179's fleet file, except for the depot's name, which no solve reads.

## Screens to find from the menu

The observer sheet records, for each one: where the participant looked first, each wrong place they
tried, in order, and whether they found it unaided.

- the depot form;
- the vehicle form;
- the driver form;
- tomorrow's roster.

## Before task 2

Whatever the task's result, the facilitator makes the data match task 2's starting state, using the
card:

1. **Correct** any value the participant entered differently: the depot's name, and vehicle 5's and
   driver 5's details.
2. **Undo** any change the participant made to vehicles 1 to 4, drivers 1 to 4 or their roster rows.
3. **Take the vehicle off every extra driver on tomorrow's roster,** such as a second new one: choose
   *No vehicle* in their row and save. No screen takes a driver off a date, but the solve in task 4
   uses only the vehicles that a driver has.
4. **Add** whatever is still missing:
   1. Rename the depot.
   2. Register vehicle 5.
   3. Register driver 5, with the account `driver-5@dispatchflow.test` and vehicle 5 as the default.
   4. On tomorrow's roster, give driver 5 a shift with vehicle 5.

Anything the screens can't undo is written on the observer sheet, and task 4 is scored against what
its screen shows.

## Observer sheet

Filled in from the recording after the session, one copy for each participant. A filled sheet stays
with the recording in the laptop's folder, outside the repository, and is deleted with it ([study
plan §10](../study-plan.md#10-data-handling)).

| Participant | Success (unaided, assisted, failed, not scored) | Time (mm:ss) | Highest hint step | Errors (count) |
|---|---|---|---|---|
| P_ | | | | |

| Screen | Looked first | Wrong places, in order | Found unaided |
|---|---|---|---|
| Depot form | | | |
| Vehicle form | | | |
| Driver form | | | |
| Tomorrow's roster | | | |

| Minute | What the participant said or did, and each error |
|---|---|
| | |

[UC-03]: ../../../requirements/use-cases.md#uc-03-set-up-the-fleet
[FR-04]: ../../../requirements/requirements.md#fleet-depots-and-shifts
[FR-05]: ../../../requirements/requirements.md#fleet-depots-and-shifts
[FR-06]: ../../../requirements/requirements.md#fleet-depots-and-shifts
[FR-54]: ../../../requirements/requirements.md#fleet-depots-and-shifts
[FR-56]: ../../../requirements/requirements.md#fleet-depots-and-shifts
[I-179]: https://github.com/NaimElijah/DispatchFlow/issues/179
[I-181]: https://github.com/NaimElijah/DispatchFlow/issues/181
[I-207]: https://github.com/NaimElijah/DispatchFlow/issues/207
[I-217]: https://github.com/NaimElijah/DispatchFlow/issues/217
[I-218]: https://github.com/NaimElijah/DispatchFlow/issues/218
[I-226]: https://github.com/NaimElijah/DispatchFlow/issues/226
