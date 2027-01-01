"""An in-memory core for the seed's tests: it answers a call as the client API's contract says."""

import re
from collections.abc import Callable
from typing import Any

from dispatchflow_research.seed.core_client import Answer, Call

type Stored = dict[str, Any]

DRIVER_ACCOUNTS = tuple(f"account-{n}" for n in range(1, 6))
DATE = r"\d{4}-\d{2}-\d{2}"
OPERATIONS = {
    "getFleetRegister": ("GET", "/fleet/register"),
    "listDrivers": ("GET", "/fleet/drivers"),
    "listOrdersOnDate": ("GET", rf"/orders\?date={DATE}"),
    "listUnlinkedDriverAccounts": ("GET", "/fleet/unlinked-driver-accounts"),
    "listFlaggedCustomers": ("GET", "/customers/flagged"),
    "addDepot": ("POST", "/fleet/depots"),
    "addVehicle": ("POST", "/fleet/vehicles"),
    "registerDriver": ("POST", "/fleet/drivers"),
    "fillDayRoster": ("POST", rf"/fleet/rosters/{DATE}/fill"),
    "registerCustomer": ("POST", "/customers"),
    "placeCustomerLocation": ("PUT", r"/customers/customer-\d+/location"),
    "placeOrder": ("POST", "/orders"),
}
"""Each operation's method and path, copied from the contract: all the core knows a call by."""


def problem(status: int, code: str, **params: object) -> Answer:
    """A refusal, in the contract's `Problem` shape."""
    title = {404: "Not Found", 412: "Precondition Failed", 422: "Unprocessable Content"}[status]
    return Answer(
        status,
        None,
        {
            "type": "about:blank",
            "title": title,
            "status": status,
            "code": code,
            "params": params,
            "traceId": "4bf92f3577b34da6a3ce929d0e0e4736",
        },
    )


class FakeCore:
    """Stores what the calls write, and checks each `If-Match` as the core does (BR-76)."""

    def __init__(self) -> None:
        self.depots: list[Stored] = []
        self.vehicles: list[Stored] = []
        self.drivers: list[Stored] = []
        self.rostered: dict[str, list[str]] = {}
        self.customers: dict[str, Stored] = {}
        self.orders: list[Stored] = []
        self.driver_accounts = list(DRIVER_ACCOUNTS)
        self.skipped: list[Stored] = []
        self.refusals: dict[str, Answer] = {}
        self.geocoded_first: set[str] = set()
        """The names of the customers the geocoding job answers for before they are placed."""
        self.flags_what_it_geocodes = True
        self.changes_on_every_read = False
        self.calls: list[Call] = []

    @property
    def writes(self) -> list[str]:
        """The operations that changed something, or tried to."""
        return [call.operation for call in self.calls if call.method != "GET"]

    def __call__(self, call: Call) -> Answer:
        method, path = OPERATIONS[call.operation]
        assert call.method == method, call
        assert re.fullmatch(path, call.path), call
        self.calls.append(call)
        if call.operation in self.refusals:
            return self.refusals[call.operation]
        handler: Callable[[Call], Answer] = getattr(self, f"_{_to_snake_case(call.operation)}")
        return handler(call)

    def _get_fleet_register(self, _call: Call) -> Answer:
        etag = self._fleet_register_etag() if self.depots else None
        return Answer(200, etag, {"depots": self.depots, "vehicles": self.vehicles})

    def _list_drivers(self, _call: Call) -> Answer:
        return Answer(200, None, {"drivers": self.drivers})

    def _list_orders_on_date(self, call: Call) -> Answer:
        date = call.path.removeprefix("/orders?date=")
        orders = [order for order in self.orders if order["date"] == date]
        return Answer(200, None, {"date": date, "orders": orders})

    def _list_unlinked_driver_accounts(self, _call: Call) -> Answer:
        linked = {driver["accountId"] for driver in self.drivers}
        accounts = [
            {"accountId": account, "address": f"{account}@dispatchflow.test"}
            for account in self.driver_accounts
            if account not in linked
        ]
        return Answer(200, None, {"accounts": accounts})

    def _add_depot(self, call: Call) -> Answer:
        if self.depots or call.headers != {"If-None-Match": "*"}:
            return problem(412, "STALE_VERSION", kind="FleetRegister")
        self.depots.append({"depotId": "depot-1", "active": True, **_require_body(call)})
        return Answer(201, self._fleet_register_etag(), {"depotId": "depot-1"})

    def _add_vehicle(self, call: Call) -> Answer:
        if call.headers != {"If-Match": self._fleet_register_etag()}:
            return problem(412, "STALE_VERSION", kind="FleetRegister")
        vehicle_id = f"vehicle-{len(self.vehicles) + 1}"
        self.vehicles.append({"vehicleId": vehicle_id, "active": True, **_require_body(call)})
        return Answer(201, self._fleet_register_etag(), {"vehicleId": vehicle_id})

    def _register_driver(self, call: Call) -> Answer:
        self.drivers.append(_require_body(call))
        return Answer(201, '"0"', {"accountId": _require_body(call)["accountId"]})

    def _fill_day_roster(self, call: Call) -> Answer:
        date = call.path.removeprefix("/fleet/rosters/").removesuffix("/fill")
        skipped = {driver["accountId"] for driver in self.skipped}
        filled = [d["accountId"] for d in self.drivers if d["accountId"] not in skipped]
        self.rostered[date] = filled
        return Answer(200, '"0"', {"filled": filled, "skipped": self.skipped})

    def _register_customer(self, call: Call) -> Answer:
        customer_id = f"customer-{len(self.customers) + 1}"
        answered_first = _require_body(call)["name"] in self.geocoded_first
        self.customers[customer_id] = {**_require_body(call), "version": 1 if answered_first else 0}
        return Answer(201, '"0"', {"customerId": customer_id})

    def _list_flagged_customers(self, _call: Call) -> Answer:
        flagged = [
            {
                "customerId": customer_id,
                "name": customer["name"],
                "address": customer["address"],
                "etag": f'"{customer["version"]}"',
                "flags": ["NO_MATCH"],
            }
            for customer_id, customer in self.customers.items()
            if customer["version"] > 0 and "location" not in customer
        ]
        if self.changes_on_every_read:
            for customer in self.customers.values():
                customer["version"] += 1
        return Answer(200, None, {"customers": flagged if self.flags_what_it_geocodes else []})

    def _place_customer_location(self, call: Call) -> Answer:
        customer_id = call.path.removeprefix("/customers/").removesuffix("/location")
        customer = self.customers[customer_id]
        if call.headers != {"If-Match": f'"{customer["version"]}"'}:
            return problem(412, "STALE_VERSION", kind="Customer", id=customer_id)
        customer["version"] += 1
        customer["location"] = _require_body(call)
        return Answer(204, f'"{customer["version"]}"', {})

    def _place_order(self, call: Call) -> Answer:
        self.orders.append(_require_body(call))
        return Answer(201, '"0"', {"orderId": f"order-{len(self.orders)}"})

    def _fleet_register_etag(self) -> str:
        """The register's version: 0 once its first depot stores it, one more at each change."""
        return f'"{len(self.depots) + len(self.vehicles) - 1}"'


def _require_body(call: Call) -> Stored:
    assert call.body is not None, f"{call.operation} sent no body"
    return dict(call.body)


def _to_snake_case(operation: str) -> str:
    return re.sub(r"(?=[A-Z])", "_", operation).lower()
