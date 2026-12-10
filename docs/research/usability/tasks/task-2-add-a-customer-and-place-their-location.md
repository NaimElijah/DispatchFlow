# Task 2: Add a customer and place their location

| | |
|---|---|
| Use case | [UC-04], through [FR-08] (customers), [FR-12] (addresses to coordinates), [FR-63] (doubtful matches flagged) and [FR-14] (dragging a location into place) |
| Screens | The customer form ([#203][I-203]), the list of flagged addresses ([#219][I-219]), and placing a location by dragging ([#220][I-220]) or without dragging ([#227][I-227]) |
| Time cap | 8 minutes |

How a session runs, the hints and the measures are in the [study plan](../study-plan.md).

## Starting state

Task 1 is done: the fleet matches [#179][I-179]'s fleet file, with the depot renamed. DispatchFlow
holds no customer and no order. The browser shows the screen where task 1 ended.

## The goal, read aloud

> A new customer phoned this morning. Add them as a customer with the details on this card. Then
> make sure DispatchFlow has their location in the right place: their entrance is the spot circled
> on the card's map.

> לקוח חדש התקשר הבוקר. הוסיפו אותו כלקוח עם הפרטים שבכרטיס. אחר כך ודאו ש־DispatchFlow מציגה את
> המיקום שלו במקום הנכון: הכניסה שלו היא הנקודה המסומנת בעיגול על המפה שבכרטיס.

## The card

The values marked *from #222* are copied at the dry run from the customer [#222][I-222] types in on
demo day. Its address is the one doubtful address of the demo day: a public place that the geocoder
can match only partly, so DispatchFlow raises an address flag on it.

| Detail | Value |
|---|---|
| The customer's name | From #222 |
| The customer's contact phone | From #222 |
| The customer's address | From #222, written exactly as the fake geocoder's mapping expects |
| Where the entrance is | A printed map of the area, from #222's notes, with the right location circled |

## Success criterion

When the participant says they are done, the facilitator checks that all of these hold:
- the customer exists with the card's name, phone and address;
- their location is on the circled spot;
- they no longer appear in the list of flagged addresses.

## Screens to find from the menu

The observer sheet records, for each one: where the participant looked first, each wrong place they
tried, in order, and whether they found it unaided.

- the customer form;
- the list of flagged addresses, or any other way the participant finds that the address is doubtful;
- the screen that places the location. #219 opens it from the list's *Place location* link.

Record which way the participant placed the location: by dragging it, or without dragging (#227).

**If the address is typed differently from the card,** the fake geocoder has no mapping for it.
Which flag the customer then gets depends on [#165][I-165]'s adapter, so check it at the dry run. The
customer still lands in the flagged list, and the task goes on. Record it as an error.

## If the task isn't finished

The facilitator finishes it from the card, so that task 3 starts from its stated state:

1. If the customer doesn't exist, create them from the card.
2. Open them from the list of flagged addresses.
3. Place the location on the circled spot, and save.

## Observer sheet

Filled in from the recording after the session, one copy for each participant. A filled sheet stays
with the recording, outside the repository, and is deleted with it ([study plan
§10](../study-plan.md#10-data-handling)).

| Participant | Success (unaided, assisted, failed) | Time (mm:ss) | Highest hint step | Errors | Placed by (drag, without dragging) |
|---|---|---|---|---|---|
| P_ | | | | | |

| Screen | Looked first | Wrong places, in order | Found unaided |
|---|---|---|---|
| Customer form | | | |
| Flagged addresses | | | |
| Placing the location | | | |

| Minute | What the participant said or did |
|---|---|
| | |

[UC-04]: ../../../requirements/use-cases.md#uc-04-keep-customers-current
[FR-08]: ../../../requirements/requirements.md#customers-and-orders
[FR-12]: ../../../requirements/requirements.md#geocoding
[FR-14]: ../../../requirements/requirements.md#geocoding
[FR-63]: ../../../requirements/requirements.md#geocoding
[I-165]: https://github.com/NaimElijah/DispatchFlow/issues/165
[I-179]: https://github.com/NaimElijah/DispatchFlow/issues/179
[I-203]: https://github.com/NaimElijah/DispatchFlow/issues/203
[I-219]: https://github.com/NaimElijah/DispatchFlow/issues/219
[I-220]: https://github.com/NaimElijah/DispatchFlow/issues/220
[I-222]: https://github.com/NaimElijah/DispatchFlow/issues/222
[I-227]: https://github.com/NaimElijah/DispatchFlow/issues/227
