# Task 3: Load tomorrow's orders

| | |
|---|---|
| Use case | [UC-05], through [FR-10] (importing a CSV file), [FR-204] (valid rows imported, rejected rows listed), [FR-412] (each rejected row's number and reason) and [FR-09] (an order through the form) |
| Screens | The import screen: upload and the rejected rows ([#224][I-224]), then confirm or discard ([#231][I-231]); the order form ([#212][I-212]) |
| Time cap | 10 minutes |

How a session runs, the hints and the measures are in the [study plan](../study-plan.md).

## Starting state

Task 2 is done:
- the fleet is complete;
- the new customer exists, with their location placed;
- tomorrow has no orders.

The desktop holds `orders-tomorrow.csv`, the demo day's file with its one bad row, and
`orders-fix.csv`, that row corrected ([#222][I-222]). The browser shows the screen where task 2
ended.

## The goal, read aloud

> The shop sent tomorrow's orders as a file, `orders-tomorrow.csv`, on the desktop. Load them into
> DispatchFlow for tomorrow. If a row can't be loaded, the shop has sent it corrected in
> `orders-fix.csv`. Then add the new customer's order from this card.

> החנות שלחה את ההזמנות של מחר בקובץ `orders-tomorrow.csv` שעל שולחן העבודה. טענו אותן ל־DispatchFlow
> למחר. אם שורה כלשהי לא נטענת, החנות שלחה אותה מתוקנת בקובץ `orders-fix.csv`. אחר כך הוסיפו את ההזמנה
> של הלקוח החדש מהכרטיס הזה.

## The card

The values marked *from #222* are copied at the dry run from the order that [#222][I-222] types in for
the new customer on demo day.

| Detail | Value |
|---|---|
| The two files | `orders-tomorrow.csv` and `orders-fix.csv`, on the desktop |
| The new customer's order: its delivery date | Tomorrow |
| Its reference | From #222 |
| Its weight, in kilograms | From #222 |
| Its time window | From #222 |
| Anything else the order form asks | From #222, or the form's default |

## Success criterion

When the participant says they are done, the facilitator checks that all of these hold:
- the first import listed one rejected row with its reason;
- the fix file then imported that row, so tomorrow holds every order of the file;
- the new customer's order is saved for tomorrow with the card's values;
- asked afterwards "Which row was left out, and why?", the participant answers in their own words
  with the reason the screen gave.

## Screens to find from the menu

The observer sheet records, for each one: where the participant looked first, each wrong place they
tried, in order, and whether they found it unaided.

- the import screen;
- the order form.

**If the participant uploads `orders-tomorrow.csv` a second time,** its imported rows come back as
duplicate references and are refused ([FR-211]), and nothing changes. Record it as an error, and let
the task go on.

## If the task isn't finished

The facilitator finishes it from the card, so that task 4 starts from its stated state:

1. Upload and confirm `orders-tomorrow.csv`, unless it is already imported.
2. Then do the same with `orders-fix.csv`, unless it is already imported.
3. Enter the new customer's order through the order form.

## Observer sheet

Filled in from the recording after the session, one copy for each participant. A filled sheet stays
with the recording, outside the repository, and is deleted with it ([study plan
§10](../study-plan.md#10-data-handling)).

| Participant | Success (unaided, assisted, failed) | Time (mm:ss) | Highest hint step | Errors | Said why the row was left out |
|---|---|---|---|---|---|
| P_ | | | | | |

| Screen | Looked first | Wrong places, in order | Found unaided |
|---|---|---|---|
| Import screen | | | |
| Order form | | | |

| Minute | What the participant said or did |
|---|---|
| | |

[UC-05]: ../../../requirements/use-cases.md#uc-05-load-the-days-orders
[FR-09]: ../../../requirements/requirements.md#customers-and-orders
[FR-10]: ../../../requirements/requirements.md#customers-and-orders
[FR-204]: ../../../requirements/requirements.md#customers-and-orders
[FR-211]: ../../../requirements/requirements.md#customers-and-orders
[FR-412]: ../../../requirements/requirements.md#customers-and-orders
[I-212]: https://github.com/NaimElijah/DispatchFlow/issues/212
[I-222]: https://github.com/NaimElijah/DispatchFlow/issues/222
[I-224]: https://github.com/NaimElijah/DispatchFlow/issues/224
[I-231]: https://github.com/NaimElijah/DispatchFlow/issues/231
