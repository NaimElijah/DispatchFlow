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

> החברה שינתה את שם המחסן, ומחר מתחיל לעבוד רכב חמישי עם נהג משלו. בעזרת הפרטים שבכרטיס, שנו את שם
> המחסן, רשמו את הרכב החדש ואת הנהג החדש, ושבצו את הנהג החדש לעבודה מחר עם הרכב החדש.

## The card

The values marked *from #179* are copied from vehicle 5 and driver 5 of #179's fleet file at the dry
run.

| Detail | Value |
|---|---|
| The depot's new name | Negev depot (מחסן הנגב) |
| The vehicle's display name | From #179 |
| The vehicle's licence plate | From #179 |
| The vehicle's weight capacity, in kilograms | From #179 |
| The vehicle's volume capacity, in litres | From #179 |
| The vehicle's start and end depot | The depot |
| The driver's name | From #179 |
| The driver's contact phone | From #179 |
| The driver's sign-in address | `driver-5@dispatchflow.test`, an account the system already holds ([#181][I-181]) |
| The driver's default shift | From #179 |
| The driver's default vehicle | The new vehicle |
| Tomorrow | The new driver works their default shift, with the new vehicle |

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

## If the task isn't finished

The facilitator finishes it from the card, so that task 2 starts from its stated state:

1. Rename the depot.
2. Register vehicle 5.
3. Register driver 5, with the account `driver-5@dispatchflow.test` and vehicle 5 as the default.
4. On tomorrow's roster, give driver 5 a shift with vehicle 5.

## Observer sheet

Filled in from the recording after the session, one copy for each participant. A filled sheet stays
with the recording, outside the repository, and is deleted with it ([study plan
§10](../study-plan.md#10-data-handling)).

| Participant | Success (unaided, assisted, failed) | Time (mm:ss) | Highest hint step | Errors |
|---|---|---|---|---|
| P_ | | | | |

| Screen | Looked first | Wrong places, in order | Found unaided |
|---|---|---|---|
| Depot form | | | |
| Vehicle form | | | |
| Driver form | | | |
| Tomorrow's roster | | | |

| Minute | What the participant said or did |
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
