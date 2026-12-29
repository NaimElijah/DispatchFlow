package com.dispatchflow.orders.adapter.out.geocoding;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.orders.application.port.out.geocoding.GeocodeQuery;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.orders.domain.ServiceArea;
import com.dispatchflow.shared.GeoPoint;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.Character.UnicodeScript;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The public Be'er Sheva places that Esri's match rate is measured on (#155, #175, ADR-085,
 * ADR-173): the committed list is complete, cites a source for every location, and holds no row that
 * would waste one of the measurement's paid lookups. The README beside the list says where it comes
 * from.
 */
class PublicPlacesListTest {

    private static final String LIST = "/orders/geocoding/beer-sheva-public-places.csv";

    /** The road data's boundary, as reached from src/backend/core, where the tests run. */
    private static final Path BOUNDARY = Path.of("../../../infra/osrm/beer-sheva.geojson");

    /** The ARD's success criterion 4 counts places, not rows. */
    private static final int FEWEST_PLACES = 100;

    /** The scripts the accuracy test covers (ADR-085), each with the letters its addresses are written in. */
    private static final Map<String, UnicodeScript> SCRIPTS =
            Map.of("he", UnicodeScript.HEBREW, "ar", UnicodeScript.ARABIC, "latin", UnicodeScript.LATIN);

    /** The municipality's datasets the locations come from, never a geocoder's map. */
    private static final Set<String> SOURCES = Set.of("addresses-br7", "health-br7", "synagogues-br7");

    /** What a second or third row of a place adds to its ID, as in {@code BS-002-3}. */
    private static final Pattern ROW_SUFFIX = Pattern.compile("(?<=-\\d{3})-\\d$");

    private static final Pattern NUMBER_WITH_A_LETTER = Pattern.compile("\\d\\p{IsHebrew}");

    private static final Pattern STREET_ABBREVIATION = Pattern.compile("^(רח|שד)['׳]");

    private static final Set<String> CITY_NAMES = Set.of("באר שבע", "Beer Sheva", "Be'er Sheva", "بئر السبع");

    private static List<Row> rows;

    /** A place, as its source names it: one place written in two ways is two rows. */
    private record Place(String source, String sourceRef) {}

    private record Row(String id, String address, String script, GeoPoint location, Place place) {

        static Row of(CSVRecord record) {
            return new Row(
                    record.get("id"),
                    record.get("address"),
                    record.get("script"),
                    GeoPoint.of(
                            Double.parseDouble(record.get("latitude")), Double.parseDouble(record.get("longitude"))),
                    new Place(record.get("source"), record.get("source_ref")));
        }

        NormalizedAddress normalized() {
            return NormalizedAddress.of(Address.of(address));
        }

        /** The ID its place's rows share, such as {@code BS-002}. */
        String placeId() {
            return ROW_SUFFIX.matcher(id).replaceFirst("");
        }

        /** The house number its location is of, as this row's script writes it, or none for a place's own point. */
        Optional<String> houseNumber() {
            String[] streetAndNumber = place.sourceRef().split("/");
            if (streetAndNumber.length < 2) {
                return Optional.empty();
            }
            String number = streetAndNumber[1];
            return Optional.of(script.equals("latin") ? number.replace('א', 'A').replace('ב', 'B') : number);
        }
    }

    @BeforeAll
    static void readTheList() throws IOException {
        CSVFormat format = CSVFormat.DEFAULT
                .builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .get();
        try (InputStream file = Objects.requireNonNull(PublicPlacesListTest.class.getResourceAsStream(LIST), LIST);
                Reader text = new InputStreamReader(file, StandardCharsets.UTF_8);
                CSVParser parser = format.parse(text)) {
            rows = parser.stream().map(Row::of).toList();
        }
    }

    @Test
    void GivenTheList_WhenRead_ThenItHasAtLeast100DistinctPlaces() {
        assertThat(rows.stream().map(Row::place).distinct()).hasSizeGreaterThanOrEqualTo(FEWEST_PLACES);
    }

    @Test
    void GivenTheList_WhenRead_ThenEveryIdIsUnique() {
        assertThat(rows)
                .extracting(Row::id)
                .doesNotHaveDuplicates()
                .allSatisfy(id -> assertThat(id).isNotBlank());
    }

    @Test
    void GivenTheList_WhenRead_ThenEveryScriptIsHeArOrLatin() {
        assertThat(rows).extracting(Row::script).isSubsetOf(SCRIPTS.keySet());
    }

    @Test
    void GivenTheList_WhenRead_ThenEveryScriptHasAtLeastOneRow() {
        assertThat(rows).extracting(Row::script).containsAll(SCRIPTS.keySet());
    }

    @Test
    void GivenTheList_WhenRead_ThenEveryLocationLiesInTheBeerShevaBoundary() throws IOException {
        ServiceArea boundary = boundary();

        assertThat(rows)
                .allSatisfy(row -> assertThat(boundary.contains(row.location()))
                        .as(row.id())
                        .isTrue());
    }

    @Test
    void GivenTheList_WhenRead_ThenEveryRowNamesItsSource() {
        assertThat(rows).allSatisfy(row -> {
            assertThat(row.place().source()).as(row.id()).isIn(SOURCES);
            assertThat(row.place().sourceRef()).as(row.id()).isNotBlank();
        });
    }

    @Test
    void GivenTheList_WhenRead_ThenRowsOfOnePlaceShareOneLocation() {
        assertThat(rows.stream()
                        .collect(Collectors.groupingBy(
                                Row::place, Collectors.mapping(Row::location, Collectors.toSet()))))
                .allSatisfy((place, locations) ->
                        assertThat(locations).as(place.toString()).hasSize(1));
    }

    /** #175 tallies by script, so a wrong label would move a row into the other script's rate. */
    @Test
    void GivenTheList_WhenRead_ThenEveryAddressIsWrittenInItsScript() {
        assertThat(rows)
                .allSatisfy(row -> assertThat(row.address()
                                .codePoints()
                                .filter(Character::isLetter)
                                .mapToObj(UnicodeScript::of)
                                .distinct())
                        .as(row.id())
                        .containsExactly(SCRIPTS.get(row.script())));
    }

    /** An address of another house would be measured against this one's location. */
    @Test
    void GivenTheList_WhenRead_ThenEveryAddressHoldsTheHouseNumberOfItsLocation() {
        assertThat(rows)
                .allSatisfy(row -> row.houseNumber()
                        .ifPresent(number -> assertThat(row.address().split("[ ,]+"))
                                .as(row.id())
                                .contains(number)));
    }

    @Test
    void GivenTheList_WhenRead_ThenEveryAddressNamesItsCity() {
        assertThat(rows).allSatisfy(row -> assertThat(CITY_NAMES).as(row.id()).anyMatch(row.address()::endsWith));
    }

    /** Places are counted by their source, so a mistyped reference would count as one more place. */
    @Test
    void GivenTheList_WhenRead_ThenEachPlaceHasOneIdAndEachIdOnePlace() {
        assertThat(rows.stream()
                        .collect(Collectors.groupingBy(
                                Row::placeId, Collectors.mapping(Row::place, Collectors.toSet()))))
                .allSatisfy((id, places) -> assertThat(places).as(id).hasSize(1));
        assertThat(rows.stream()
                        .collect(Collectors.groupingBy(
                                Row::place, Collectors.mapping(Row::placeId, Collectors.toSet()))))
                .allSatisfy((place, ids) -> assertThat(ids).as(place.toString()).hasSize(1));
    }

    /** Only these rows can show whether FR-140 needs more than FR-398 does (#175). */
    @Test
    void GivenTheList_WhenRead_ThenSomePlacesAreSpelledInHebrewInTwoWays() {
        assertThat(rows.stream()
                        .filter(row -> row.script().equals("he"))
                        .collect(Collectors.groupingBy(Row::place, Collectors.counting()))
                        .values())
                .anyMatch(spellings -> spellings > 1);
    }

    @Test
    void GivenTheList_WhenRead_ThenItHoldsTheAddressesThatAreHardToFind() {
        assertThat(rows)
                .as("a house number with a letter")
                .anyMatch(row -> NUMBER_WITH_A_LETTER.matcher(row.address()).find());
        assertThat(rows)
                .as("no house number")
                .anyMatch(row -> row.address().chars().noneMatch(Character::isDigit));
        assertThat(rows)
                .as("an abbreviated street or boulevard")
                .anyMatch(row -> STREET_ABBREVIATION.matcher(row.address()).find());
    }

    /** Two rows that normalize alike would pay Esri twice for one answer (FR-398, ADR-200). */
    @Test
    void GivenTheList_WhenRead_ThenNoTwoRowsAreSentAsTheSameText() {
        assertThat(rows).extracting(row -> row.normalized().text()).doesNotHaveDuplicates();
    }

    /** A public place has no door details, so a cut here would be a cut into the address (ADR-205). */
    @Test
    void GivenTheList_WhenRead_ThenNoAddressLosesAWordToTheDoorDetailsCut() {
        assertThat(rows)
                .allSatisfy(row -> assertThat(AddressDetails.withoutDoorDetails(row.normalized())
                                .map(GeocodeQuery::text))
                        .as(row.id())
                        .hasValue(row.normalized().text()));
    }

    /** The committed boundary's one ring; {@code BoundaryFileServiceAreasTest} checks the file itself. */
    private static ServiceArea boundary() throws IOException {
        JsonNode ring = JsonMapper.builder()
                .build()
                .readTree(Files.readAllBytes(BOUNDARY))
                .path("geometry")
                .path("coordinates")
                .path(0);
        Coordinate[] corners = ring.values().stream()
                .map(corner -> new Coordinate(
                        corner.path(0).doubleValue(), corner.path(1).doubleValue()))
                .toArray(Coordinate[]::new);
        return ServiceArea.of(new GeometryFactory().createPolygon(corners));
    }
}
