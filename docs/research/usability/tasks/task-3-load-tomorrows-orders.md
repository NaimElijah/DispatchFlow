# Task 3: Load tomorrow's orders

| | |
|---|---|
| Use case | [UC-05], through [FR-10] (importing a CSV file), [FR-204] (valid rows imported, rejected rows listed), [FR-412] (each rejected row's number and reason) and [FR-09] (an order through the form) |
| Screens | The import screen: upload and the rejected rows ([#224][I-224]), then confirm or discard ([#231][I-231]); the order form ([#212][I-212]) |
| Time cap | 10 minutes |

How a session runs, the hints and the measures are in the [study plan](../study-plan.md).

## Starting state

Task 2's end state holds:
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

Printed in the participant's language. The values marked *from #222* are copied at the dry run from
the order that [#222][I-222] types in for the new customer on demo day.

| Detail | פרט | Value |
|---|---|---|
| The two files | שני הקבצים | `orders-tomorrow.csv` and `orders-fix.csv`, on the desktop / על שולחן העבודה |
| The new customer's order: its delivery date | ההזמנה של הלקוח החדש: תאריך החלוקה | Tomorrow / מחר |
| Its reference | מספר ההזמנה | From #222 |
| Its weight, in kilograms | המשקל, בק״ג | From #222 |
| Its time window | חלון הזמן | From #222 |
| Anything else the order form asks | כל פרט אחר שטופס ההזמנה מבקש | From #222, or the form's default / או ברירת המחדל של הטופס |

## Success criterion

When the participant says they are done, the facilitator checks that all of these hold:
- tomorrow holds every order of the two files once;
- tomorrow holds the new customer's order, with the card's values;
- asked "Which row was left out, and why?" ([study plan §7](../study-plan.md#7-the-session)), the
  participant names the rule the screen's reason states, in any words. For example, "the window
  ends before it starts".

The order in which the files were uploaded doesn't matter. Only the end state does.

## Screens to find from the menu

The observer sheet records, for each one: where the participant looked first, each wrong place they
tried, in order, and whether they found it unaided.

- the import screen;
- the order form.

**If the participant uploads `orders-tomorrow.csv` a second time,** its imported rows come back as
duplicate references and are refused ([FR-211]), and nothing changes. The same holds for the card's
order typed twice with the card's reference. Typed again without it, the order is accepted a second
time. Either way, record it as an error, and let the task go on.

## Before task 4

Whatever the task's result, the facilitator makes the data match task 4's starting state, using the
card:

1. **Import what is missing.** Upload and confirm `orders-tomorrow.csv`, then `orders-fix.csv`, each
   unless its orders are already imported. A row already imported is refused as a duplicate and
   changes nothing.
2. **Correct the new customer's order** to the card's values, or enter it through the order form if
   it is missing.
3. **Remove any order the participant added beyond the two files and the card's order,** such as the
   card's order entered a second time, wherever the screens offer a way.
4. **Note any order the screens can't undo or remove,** such as an order placed on the wrong
   customer, on the observer sheet. Task 4 is scored against what its screen shows.

## Observer sheet

Filled in from the recording after the session, one copy for each participant. A filled sheet stays
with the recording in the laptop's folder, outside the repository, and is deleted with it ([study
plan §10](../study-plan.md#10-data-handling)).

| Participant | Success (unaided, assisted, failed, not scored) | Time (mm:ss) | Highest hint step | Errors (count) | Named the rule behind the left-out row |
|---|---|---|---|---|---|
| P_ | | | | | |

| Screen | Looked first | Wrong places, in order | Found unaided |
|---|---|---|---|
| Import screen | | | |
| Order form | | | |

| Minute | What the participant said or did, and each error |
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
