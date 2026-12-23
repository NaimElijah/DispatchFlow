"""The fake Esri's stubs for a day's addresses, each matching the text the core sends (#165, #179).

The core never sends an address as typed: it sends `NormalizedAddress.text()` (FR-398) with the
apartment, floor, entrance and code details cut (ADR-173 decision 1, ADR-205). So a stub matches
that form, which `normalize` computes here as the core's `NormalizedAddress.normalize` does, step
for step. The cut isn't copied: `holds_a_door_detail` turns away any address the cut could touch,
so a day's address is sent as its normalized text whole. The core's `FakeEsriStubsTest` runs every
demo address through its own normalizer and cutter against these stubs, so a drift between the two
fails there.

A stub copies the answer shape of `infra/deploy/wiremock/README.md`: an exact match is one
`PointAddress` candidate scoring 100, and the one doubtful address a `StreetName` candidate scoring
95, which the core reads as partial (ADR-173 decision 2). Esri answers in WGS 84, the longitude in
`location.x` and the latitude in `location.y`. The points are OpenStreetMap's, never Esri's: no
Esri answer enters the repository (ADR-200).
"""

import json
import re
import unicodedata
from collections.abc import Sequence
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Final

GERESH: Final = "\u05f3"
GERSHAYIM: Final = "\u05f4"
_GERESH_VARIANTS: Final = re.compile("['\u2018\u2019`]")
_GERSHAYIM_VARIANTS: Final = re.compile(f'{GERESH}{GERESH}|["\u201c\u201d]')
_WHITESPACE: Final = re.compile(r"\s+")
ABBREVIATIONS: Final = (
    (f"רח{GERESH}", "רחוב"),
    (f"שד{GERESH}", "שדרות"),
    (f"ת{GERSHAYIM}א", "תל אביב"),
    (f"שכ{GERESH}", "שכונה"),
    (f"סמ{GERESH}", "סמטה"),
    (f"ת{GERSHAYIM}ד", "תא דואר"),
    (f"דיר{GERESH}", "דירה"),
    (f"כנ{GERESH}", "כניסה"),
    (f"מס{GERESH}", "מספר"),
)
"""The core's table of abbreviations (ADR-086, ADR-102, ADR-137), each a whole word."""
DOOR_DETAIL_WORDS: Final = frozenset(
    {
        "קוד",
        "קודן",
        "דירה",
        "קומה",
        "כניסה",
        "code",
        "apartment",
        "apt",
        "flat",
        "floor",
        "entrance",
    }
)
"""Every word the core's `AddressDetails` starts a cut at, in its normalized spelling."""
CODE_PREFIX_LETTERS: Final = "והבלש"
"""The letters the cut lets stand before a code marker, as in `הקוד` (ADR-205)."""
MOST_PREFIX_LETTERS: Final = 2

SERVER_PATH: Final = "/arcgis/rest/services/World/GeocodeServer/findAddressCandidates"
STUB_PRIORITY: Final = 1
"""Every stub's priority but the catch-all's, which is 10."""
EXACT_TYPE: Final = "PointAddress"
EXACT_SCORE: Final = 100
PARTIAL_TYPE: Final = "StreetName"
PARTIAL_SCORE: Final = 95
WGS_84: Final = 4326


@dataclass(frozen=True)
class Place:
    """An address as typed, and where it stands in WGS 84 degrees."""

    address: str
    longitude: float
    latitude: float


def normalize(typed: str) -> str:
    """The text the core matches and sends an address by (FR-398), as `NormalizedAddress` makes it.

    Format characters go, then NFC; combining marks go, then NFC again; every geresh and gershayim
    look-alike becomes the one; a geresh ends its word; any other character that is no letter, digit
    or space becomes a space; spaces collapse; abbreviations expand; Latin letters go lower case.
    """
    unformatted = "".join(c for c in typed if unicodedata.category(c) != "Cf")
    composed = unicodedata.normalize("NFC", unformatted)
    unmarked = "".join(c for c in composed if unicodedata.category(c) != "Mn")
    visible = unicodedata.normalize("NFC", unmarked)
    geresh = _GERESH_VARIANTS.sub(GERESH, visible)
    gershayim = _GERSHAYIM_VARIANTS.sub(GERSHAYIM, geresh)
    word_ends = re.sub(f"{GERESH}(?=[^\\W\\d_])", f"{GERESH} ", gershayim)
    spaced = "".join(c if _is_kept(c) else " " for c in word_ends)
    expanded = _WHITESPACE.sub(" ", spaced).strip()
    for abbreviation, expansion in ABBREVIATIONS:
        expanded = re.sub(rf"(?<!\w){re.escape(abbreviation)}(?!\w)", expansion, expanded)
    return "".join(_lower_case_latin(c) for c in expanded)


def holds_a_door_detail(typed: str) -> bool:
    """Whether the core's cut could take a word from the address, so it isn't sent as normalized.

    A word counts when it starts with one of `DOOR_DETAIL_WORDS`, after at most two of the code
    prefix letters. That turns away more than the cut takes, such as a street named for a floor,
    which is safe: a day needs only some of the houses.
    """
    for word in normalize(typed).split(" "):
        for skipped in range(MOST_PREFIX_LETTERS + 1):
            prefix, rest = word[:skipped], word[skipped:]
            if all(letter in CODE_PREFIX_LETTERS for letter in prefix) and rest.startswith(
                tuple(DOOR_DETAIL_WORDS)
            ):
                return True
    return False


def stub(place: Place, *, doubtful: bool) -> dict[str, Any]:
    """The WireMock mapping that answers the place's normalized address with its location.

    Args:
        place: The address and its location.
        doubtful: Whether Esri is to answer the street alone, which the core reads as partial.

    Returns:
        The mapping, ready for `json.dump`.
    """
    addr_type, score = (PARTIAL_TYPE, PARTIAL_SCORE) if doubtful else (EXACT_TYPE, EXACT_SCORE)
    candidate = {
        "address": place.address,
        "location": {"x": place.longitude, "y": place.latitude},
        "score": score,
        "attributes": {"Score": score, "Addr_type": addr_type},
    }
    return {
        "priority": STUB_PRIORITY,
        "request": {
            "method": "POST",
            "urlPath": SERVER_PATH,
            "formParameters": {"SingleLine": {"equalTo": normalize(place.address)}},
        },
        "response": {
            "status": 200,
            "headers": {"Content-Type": "application/json"},
            "jsonBody": {
                "spatialReference": {"wkid": WGS_84, "latestWkid": WGS_84},
                "candidates": [candidate],
            },
        },
    }


def write_stubs(places: Sequence[Place], folder: Path, prefix: str, doubtful: str | None) -> int:
    """Writes one stub per place into the folder, after deleting the stubs it wrote there before.

    The files are `<prefix>-001.json` and on, in the places' order. Only files of that form are
    deleted, so a hand-written stub beside them stays.

    Args:
        places: The day's places, each address sent as its normalized text whole.
        folder: The mappings folder the stubs go in, created when missing.
        prefix: What every stub's file name starts with.
        doubtful: The one address, as typed, answered as a partial match, or None for none.

    Returns:
        How many stubs were written.

    Raises:
        ValueError: When the doubtful address is none of the places', or two places are sent as one
            text, or an address holds a door detail.
        OSError: When a file can't be written or deleted.
    """
    texts = [normalize(place.address) for place in places]
    if len(set(texts)) != len(texts):
        raise ValueError("two of the places' addresses are sent as one text")
    if doubtful is not None and doubtful not in {place.address for place in places}:
        raise ValueError(f"the doubtful address {doubtful!r} is none of the day's addresses")
    detailed = [place.address for place in places if holds_a_door_detail(place.address)]
    if detailed:
        raise ValueError(f"the core would cut a door detail from {detailed[0]!r}")
    folder.mkdir(parents=True, exist_ok=True)
    for old in folder.glob(f"{prefix}-*.json"):
        old.unlink()
    for number, place in enumerate(places, 1):
        mapping = stub(place, doubtful=place.address == doubtful)
        text = json.dumps(mapping, ensure_ascii=False, indent=2) + "\n"
        (folder / f"{prefix}-{number:03d}.json").write_text(text, encoding="utf-8")
    return len(places)


def _is_kept(character: str) -> bool:
    """A letter, a digit, a space, the geresh or the gershayim, as the core's punctuation step."""
    category = unicodedata.category(character)
    return (
        category.startswith(("L", "N")) or character.isspace() or character in (GERESH, GERSHAYIM)
    )


def _lower_case_latin(character: str) -> str:
    """The character in lower case when it is a Latin letter; any other is left as it is."""
    if not unicodedata.name(character, "").startswith("LATIN"):
        return character
    lowered = character.lower()
    return lowered if len(lowered) == 1 else character
