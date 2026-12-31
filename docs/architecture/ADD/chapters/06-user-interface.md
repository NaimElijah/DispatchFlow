# 6. User Interface Draft

## 6.1 The web app's menu

`Built in the Alpha`

The top bar has four areas, and each area has its pages (Figure 6.1). The app opens on tomorrow's
plan.

<!-- figure height=45 -->
```mermaid
flowchart TD
    app["DispatchFlow web app"] --> plan["Plan<br/>Plan of a date: /plans/:date"]
    app --> orders["Orders<br/>All orders: /orders/all<br/>New order: /orders/new<br/>Import: /orders/import"]
    app --> customers["Customers<br/>All: /customers/all<br/>Flagged: /customers/flagged<br/>New: /customers/new<br/>Place: /customers/:id/location"]
    app --> fleet["Fleet<br/>Depots: /fleet/depots<br/>Vehicles: /fleet/vehicles<br/>Drivers: /fleet/drivers<br/>Roster: /fleet/roster/:date"]
```
*Figure 6.1: The menu and its pages. The page that places a location opens from a customer's flag,
not from the menu.*

## 6.2 The main screens

`Built in the Alpha`

Table 6.1 gives what each main screen takes and shows. Figures 6.2 to 6.5 show all but the order form.

**Table 6.1.** Inputs and outputs of five screens.

| Screen | Inputs | Outputs | Use case |
|---|---|---|---|
| Planning | Date; *Open a plan*; *Plan routes*; a chosen route or stop | Solve progress; validator verdict; totals; route cards; dropped orders with reasons; left-out vehicles; map; stop table | UC-06 |
| Import | A CSV file; *Confirm import* or *Discard* | Row counts; rejected rows with reasons; preview table; time left; what was imported | UC-05 |
| Place a location | A flagged customer; a drag, a click or the keyboard; *Save location* | Flagged customers with their flags; map with the old and new location | UC-04 |
| New order | Customer, date, time window, weight, volume, service time, priority, delivery details | Matching customers; an error on each refused field; a saved notice | UC-05 |
| Roster | Date; each driver's shift and vehicle; *Save*; *Fill from defaults* | Drivers with vehicle, capacities, depots and state; who is not yet on the date; fleet capacity | UC-03 |

A route card shows its times, driver, stops, distance and load against capacity. The stop table shows each stop's
planned arrival, order, address, time window and weight. The Alpha's map holds Be'er Sheva only.

<!-- figure height=48 -->
![Figure 6.2: Importing a day's orders: one row rejected, 59 ready](../images/import.png)

<!-- figure height=80 -->
![Figure 6.3: The planning screen, with route cards, the map and the stops of a route](../images/planning.png)

<!-- figure height=54 -->
![Figure 6.4: Placing a flagged customer's location](../images/flagged-location.png) ![Figure 6.5: The roster of a date](../images/roster.png)

## 6.3 Screens designed and not built

`Designed, not built yet`

Figures 6.6 and 6.7 are mockups with sample values. Neither screen exists. They were drawn as the Alpha's optional
part, hence the stamp on the first. The driver's screens will run in a phone's browser and in the phone app.

- **The driver's route and proof of delivery (UC-08).** Inputs: *Arrived*, *Delivered* or
  *Failed* on the next stop, then a photo or a signature and an optional note. Outputs: the stops
  in order, each with its address, time window, planned arrival and state.
- **The daily summary (UC-12).** Inputs: the date and *Export*. Outputs: distance, driver-hours,
  planned on-time share and dropped orders, each against a simple *nearest-neighbour* plan (always
  drive to the closest next stop), and the distance per route.

<!-- figure height=58 -->
![Figure 6.6: Mockup, not built: the driver's route and proof of delivery](../images/driver-route.png) ![Figure 6.7: Mockup, not built: the daily summary](../images/reports.png)

## 6.4 What holds for every screen

`Built in the Alpha`

- **Language.** A switch in the top bar changes between English and Hebrew. In Hebrew the whole
  page runs right to left. A name or an address keeps its own reading direction. The choice is
  kept on that device.
- **Errors.** A message says what happened and what to do next, in the chosen language. A refused
  value is marked on its field. An error from the server also shows a reference number, which finds
  it in the logs. If someone else changed a record first, the screen does not overwrite it: it asks
  you to reload, or reads it again.
- **Desktop browser.** The screens are made for the current and previous major versions of Chrome
  and Edge, at 1366×768 or larger. A phone browser is required only for the driver screens, which
  are not built.
- **No sign-in.** No screen asks who the user is yet. Sign-in and roles are
  `Designed, not built yet`.
