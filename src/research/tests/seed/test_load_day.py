"""The seed loads its committed day into the core, or stops and says why.

`fake_core.py` stands in for the core.
"""

import json
import re
from datetime import UTC, datetime

import pytest

from dispatchflow_research.generator.addresses import BEER_SHEVA_BOX
from dispatchflow_research.generator.day import PHONE_RANGE
from dispatchflow_research.generator.fake_esri import holds_a_door_detail, normalize_address
from dispatchflow_research.seed.core_client import Answer, Call, CoreCallError, JsonObject
from dispatchflow_research.seed.load_day import DAY_FILE, main, read_day
from tests.seed.fake_core import DRIVER_ACCOUNTS, FakeCore, problem

# 23:30 on 23 December 2026 in UTC is already 01:30 on the 24th in Israel.
LATE_EVENING_UTC = datetime(2026, 12, 23, 23, 30, tzinfo=UTC)
SEED_DATE = "2026-12-30"
OTHER_DATE = "2027-01-04"
DAY = read_day()


@pytest.fixture
def core() -> FakeCore:
    return FakeCore()


def seed(core: FakeCore, *arguments: str) -> None:
    main(list(arguments), now=lambda: LATE_EVENING_UTC, send=core)


def seed_and_get_refusal(core: FakeCore, *arguments: str) -> str:
    """What the command says on its way out with a failure."""
    with pytest.raises(SystemExit) as stopped:
        seed(core, *arguments)
    assert isinstance(stopped.value.code, str), "a stopped seed exits with its reason"
    return stopped.value.code


def test_given_an_empty_database_when_seeding_then_it_holds_the_whole_day(
    core: FakeCore, capsys: pytest.CaptureFixture[str]
) -> None:
    seed(core, SEED_DATE)

    assert [depot["name"] for depot in core.depots] == [DAY.depot["name"]]
    assert [v["name"] for v in core.vehicles] == [v.vehicle["name"] for v in DAY.vehicles]
    assert all(v["startDepotId"] == v["endDepotId"] == "depot-1" for v in core.vehicles)
    assert [d["accountId"] for d in core.drivers] == list(DRIVER_ACCOUNTS)
    assert core.rostered == {SEED_DATE: list(DRIVER_ACCOUNTS)}
    assert [c["name"] for c in core.customers.values()] == [
        c.customer["name"] for c in DAY.customers
    ]
    assert [c["location"] for c in core.customers.values()] == [c.location for c in DAY.customers]
    assert [order["customerId"] for order in core.orders] == list(core.customers)
    said = capsys.readouterr().out
    assert "1 depot, 5 vehicles, 5 drivers, 20 customers and 20 orders on 2026-12-30" in said
    assert f"http://localhost:5173/plans/{SEED_DATE}" in said


def test_given_the_day_when_seeding_then_every_request_carries_its_whole_entry(
    core: FakeCore,
) -> None:
    seed(core, SEED_DATE)

    def bodies_sent_to(operation: str) -> list[JsonObject | None]:
        return [call.body for call in core.calls if call.operation == operation]

    depot = {"startDepotId": "depot-1", "endDepotId": "depot-1"}
    assert bodies_sent_to("addDepot") == [DAY.depot]
    assert bodies_sent_to("addVehicle") == [{**v.vehicle, **depot} for v in DAY.vehicles]
    assert bodies_sent_to("registerDriver") == [
        {**v.driver, "accountId": f"account-{n}", "defaultVehicleId": f"vehicle-{n}"}
        for n, v in enumerate(DAY.vehicles, 1)
    ]
    assert bodies_sent_to("registerCustomer") == [c.customer for c in DAY.customers]
    assert bodies_sent_to("placeCustomerLocation") == [c.location for c in DAY.customers]
    assert bodies_sent_to("placeOrder") == [
        {**c.order, "customerId": f"customer-{n}", "date": SEED_DATE}
        for n, c in enumerate(DAY.customers, 1)
    ]


def test_given_the_day_when_seeding_then_each_driver_drives_their_own_vehicle(
    core: FakeCore,
) -> None:
    seed(core, SEED_DATE)

    names = {vehicle["vehicleId"]: vehicle["name"] for vehicle in core.vehicles}
    assert [(d["name"], names[d["defaultVehicleId"]]) for d in core.drivers] == [
        (v.driver["name"], v.vehicle["name"]) for v in DAY.vehicles
    ]


def test_given_a_date_when_seeding_then_every_shift_and_window_falls_on_that_date(
    core: FakeCore,
) -> None:
    seed(core, SEED_DATE)

    assert list(core.rostered) == [SEED_DATE]
    assert [d["defaultShift"] for d in core.drivers] == [
        v.driver["defaultShift"] for v in DAY.vehicles
    ]
    assert {order["date"] for order in core.orders} == {SEED_DATE}
    assert [order["window"] for order in core.orders] == [c.order["window"] for c in DAY.customers]


def test_given_no_date_when_seeding_then_tomorrow_in_israel_is_used(core: FakeCore) -> None:
    seed(core)

    assert list(core.rostered) == ["2026-12-25"]
    assert {order["date"] for order in core.orders} == {"2026-12-25"}


def test_given_a_date_in_the_past_when_seeding_then_it_is_refused(
    core: FakeCore, capsys: pytest.CaptureFixture[str]
) -> None:
    with pytest.raises(SystemExit):
        seed(core, "2026-12-23")

    assert "2026-12-23 is in the past: today in Israel is 2026-12-24" in capsys.readouterr().err
    assert core.calls == []


def test_given_a_date_over_a_year_ahead_when_seeding_then_it_is_refused(
    core: FakeCore, capsys: pytest.CaptureFixture[str]
) -> None:
    with pytest.raises(SystemExit):
        seed(core, "2027-12-25")

    assert "the core takes orders up to 2027-12-24" in capsys.readouterr().err
    assert core.calls == []


def test_given_a_refused_call_when_seeding_then_it_stops_and_names_the_operation(
    core: FakeCore,
) -> None:
    core.refusals["registerDriver"] = problem(422, "INVALID_PHONE_NUMBER", field="phone")

    said = seed_and_get_refusal(core, SEED_DATE)

    assert "registerDriver was refused: 422 Unprocessable Content, INVALID_PHONE_NUMBER" in said
    assert '{"field": "phone"}' in said
    assert "4bf92f3577b34da6a3ce929d0e0e4736" in said
    assert "just db-reset" in said
    assert core.writes[-1] == "registerDriver"
    assert core.customers == {}


def test_given_list_orders_on_date_answers_an_order_when_seeding_then_it_stops_before_writing_and_names_db_reset(  # noqa: E501 (the name states the whole case)
    core: FakeCore,
) -> None:
    core.orders.append({"orderId": "order-0", "date": SEED_DATE})

    said = seed_and_get_refusal(core, SEED_DATE)

    assert "orders on 2026-12-30" in said
    assert "just db-reset" in said
    assert core.writes == []


def test_given_an_order_on_another_date_when_seeding_then_the_day_is_loaded(core: FakeCore) -> None:
    core.orders.append({"orderId": "order-0", "date": OTHER_DATE})

    seed(core, SEED_DATE)

    assert len([order for order in core.orders if order["date"] == SEED_DATE]) == 20


def test_given_a_driver_record_already_exists_when_seeding_then_it_stops_before_writing_and_names_db_reset(  # noqa: E501 (the name states the whole case)
    core: FakeCore,
) -> None:
    core.drivers.append({"accountId": "account-1"})

    said = seed_and_get_refusal(core, SEED_DATE)

    assert "drivers" in said
    assert "just db-reset" in said
    assert core.writes == []


@pytest.mark.parametrize("held", ["depots", "vehicles"])
def test_given_a_fleet_already_exists_when_seeding_then_it_stops_before_writing_and_names_db_reset(
    core: FakeCore, held: str
) -> None:
    getattr(core, held).append({"name": "North"})

    said = seed_and_get_refusal(core, SEED_DATE)

    assert "a fleet" in said
    assert "just db-reset" in said
    assert core.writes == []


@pytest.mark.parametrize("second_date", [SEED_DATE, OTHER_DATE])
def test_given_a_seeded_database_when_seeding_again_then_it_stops_without_writing(
    core: FakeCore, second_date: str
) -> None:
    seed(core, SEED_DATE)
    written = list(core.writes)

    said = seed_and_get_refusal(core, second_date)

    assert "Nothing was written" in said
    assert core.writes == written


@pytest.mark.parametrize("failed", ["addVehicle", "registerDriver", "registerCustomer"])
def test_given_a_seed_that_stopped_halfway_when_seeding_again_then_it_stops_without_writing(
    core: FakeCore, failed: str
) -> None:
    core.refusals[failed] = problem(422, "BROKEN")
    seed_and_get_refusal(core, SEED_DATE)
    core.refusals.clear()
    written = list(core.writes)

    said = seed_and_get_refusal(core, SEED_DATE)

    assert "Nothing was written" in said
    assert core.writes == written


def test_given_too_few_driver_accounts_when_seeding_then_it_stops_before_writing(
    core: FakeCore,
) -> None:
    core.driver_accounts = core.driver_accounts[:4]

    said = seed_and_get_refusal(core, SEED_DATE)

    assert "5 drivers" in said
    assert "4 accounts" in said
    assert core.writes == []


def test_given_more_driver_accounts_than_drivers_when_seeding_then_the_first_are_used(
    core: FakeCore,
) -> None:
    core.driver_accounts.append("account-6")

    seed(core, SEED_DATE)

    assert [driver["accountId"] for driver in core.drivers] == list(DRIVER_ACCOUNTS)


def test_given_a_new_record_with_no_version_when_seeding_then_it_stops_naming_the_operation(
    core: FakeCore,
) -> None:
    core.refusals["addDepot"] = Answer(201, None, {"depotId": "depot-1"})

    said = seed_and_get_refusal(core, SEED_DATE)

    assert "addDepot answered no ETag" in said
    assert "just db-reset" in said


def test_given_a_driver_the_fill_skips_when_seeding_then_it_stops_and_names_the_reason(
    core: FakeCore,
) -> None:
    core.skipped = [{"accountId": "account-3", "code": "VEHICLE_NOT_ACTIVE", "params": {}}]

    said = seed_and_get_refusal(core, SEED_DATE)

    assert "fillDayRoster" in said
    assert "VEHICLE_NOT_ACTIVE" in said
    assert "just db-reset" in said
    assert core.customers == {}


def test_given_the_geocoding_job_answers_first_when_seeding_then_the_location_is_still_placed(
    core: FakeCore,
) -> None:
    core.geocoded_first = {DAY.customers[3].customer["name"], DAY.customers[17].customer["name"]}

    seed(core, SEED_DATE)

    assert [c["location"] for c in core.customers.values()] == [c.location for c in DAY.customers]
    assert len(core.orders) == 20


def test_given_another_flagged_customer_when_the_job_answers_first_then_its_version_is_not_used(
    core: FakeCore,
) -> None:
    core.customers["customer-0"] = {"name": "Dana", "address": "Herzl 1", "version": 7}
    core.geocoded_first = {DAY.customers[0].customer["name"]}

    seed(core, SEED_DATE)

    assert len(core.orders) == 20
    assert "location" not in core.customers["customer-0"]


def test_given_a_geocoded_customer_that_is_not_flagged_when_seeding_then_it_stops(
    core: FakeCore,
) -> None:
    core.geocoded_first = {DAY.customers[0].customer["name"]}
    core.flags_what_it_geocodes = False

    said = seed_and_get_refusal(core, SEED_DATE)

    assert "placeCustomerLocation was refused: 412 Precondition Failed, STALE_VERSION" in said
    assert core.orders == []


def test_given_a_customer_that_keeps_changing_when_seeding_then_it_is_placed_twice_at_most(
    core: FakeCore,
) -> None:
    core.geocoded_first = {DAY.customers[0].customer["name"]}
    core.changes_on_every_read = True

    said = seed_and_get_refusal(core, SEED_DATE)

    assert "placeCustomerLocation was refused: 412" in said
    assert core.writes.count("placeCustomerLocation") == 2


def test_given_a_location_refused_for_a_rule_when_seeding_then_it_is_not_tried_again(
    core: FakeCore,
) -> None:
    core.refusals["placeCustomerLocation"] = problem(422, "OUTSIDE_SERVICE_AREA")
    # The flagged list has a version to try again with, so only the refusal's status holds it back.
    core.geocoded_first = {DAY.customers[0].customer["name"]}

    said = seed_and_get_refusal(core, SEED_DATE)

    assert "OUTSIDE_SERVICE_AREA" in said
    assert core.writes.count("placeCustomerLocation") == 1


def test_given_no_core_when_seeding_then_it_says_so_and_never_names_db_reset() -> None:
    def unreachable(call: Call) -> Answer:
        raise CoreCallError(f"{call.operation}: no core answers")

    with pytest.raises(SystemExit) as stopped:
        main([SEED_DATE], now=lambda: LATE_EVENING_UTC, send=unreachable)

    assert "no core answers" in str(stopped.value.code)
    assert "db-reset" not in str(stopped.value.code)


@pytest.mark.parametrize(
    "url",
    [
        "localhost:8080",
        "ftp://127.0.0.1",
        "http://",
        "http://[",
        "http://someone:not-a-secret@127.0.0.1:8080",
    ],
)
def test_given_an_address_the_seed_cannot_use_when_seeding_then_it_is_refused_and_never_printed(
    url: str, monkeypatch: pytest.MonkeyPatch, capsys: pytest.CaptureFixture[str]
) -> None:
    monkeypatch.setenv("DISPATCHFLOW_CORE_URL", url)

    with pytest.raises(SystemExit):
        main([SEED_DATE], now=lambda: LATE_EVENING_UTC)

    said = capsys.readouterr().err
    assert "DISPATCHFLOW_CORE_URL must be an http or https URL" in said
    assert url not in said


def test_given_the_committed_day_when_read_then_it_has_5_vehicles_and_20_orders() -> None:
    assert len(DAY.vehicles) == 5
    assert len(DAY.customers) == 20


@pytest.mark.parametrize(
    ("capacity", "load"), [("capacityKg", "weight"), ("capacityLitres", "volume")]
)
def test_given_the_committed_day_when_read_then_its_fleet_carries_it_with_room_to_spare(
    capacity: str, load: str
) -> None:
    capacities = [v.vehicle[capacity] for v in DAY.vehicles]
    loads = [c.order[load] for c in DAY.customers]

    assert max(loads) <= min(capacities)
    assert sum(loads) * 1.25 < sum(capacities)


def test_given_the_committed_day_when_read_then_it_needs_at_least_4_vehicles() -> None:
    largest_first = sorted((v.vehicle["capacityLitres"] for v in DAY.vehicles), reverse=True)

    assert sum(largest_first[:3]) < sum(c.order["volume"] for c in DAY.customers)


def test_given_the_committed_day_when_read_then_no_name_plate_or_address_repeats() -> None:
    for values in (
        [v.vehicle["name"] for v in DAY.vehicles],
        [v.vehicle["plate"] for v in DAY.vehicles],
        [v.driver["name"] for v in DAY.vehicles],
        [c.customer["name"] for c in DAY.customers],
        [normalize_address(c.customer["address"]) for c in DAY.customers],
        [(c.location["latitude"], c.location["longitude"]) for c in DAY.customers],
    ):
        assert len(set(values)) == len(values)


def test_given_the_committed_day_when_read_then_every_phone_is_reserved_and_its_own() -> None:
    phones = [v.driver["phone"] for v in DAY.vehicles] + [
        c.customer["phone"] for c in DAY.customers
    ]

    assert all(re.fullmatch(r"050-\d{7}", phone) for phone in phones)
    assert all(int(phone.replace("-", "")) in PHONE_RANGE for phone in phones)
    assert len(set(phones)) == len(phones)


def test_given_the_committed_day_when_read_then_every_place_is_inside_the_service_area() -> None:
    for place in [DAY.depot["location"], *(c.location for c in DAY.customers)]:
        assert BEER_SHEVA_BOX.contains(place["longitude"], place["latitude"]), place


def test_given_the_committed_day_when_read_then_every_address_is_in_be_er_sheva_with_no_door_detail(  # noqa: E501 (the name states the whole case)
) -> None:
    for address in (c.customer["address"] for c in DAY.customers):
        assert address.endswith(", באר שבע"), address
        assert not holds_a_door_detail(address), address


def test_given_the_committed_day_when_read_then_a_shift_and_the_depot_hold_every_window() -> None:
    hours = DAY.depot["hours"]
    shifts = [v.driver["defaultShift"] for v in DAY.vehicles]

    for window in (c.order["window"] for c in DAY.customers):
        assert hours["opens"] <= window["start"] < window["end"] <= hours["closes"]
        assert any(s["start"] <= window["start"] and window["end"] <= s["end"] for s in shifts)


def test_given_the_committed_day_when_read_then_the_day_file_ends_in_one_newline() -> None:
    text = DAY_FILE.read_text(encoding="utf-8")

    assert text == json.dumps(json.loads(text), ensure_ascii=False, indent=2) + "\n"
