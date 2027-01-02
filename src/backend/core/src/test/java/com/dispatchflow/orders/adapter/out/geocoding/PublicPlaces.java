package com.dispatchflow.orders.adapter.out.geocoding;

import com.dispatchflow.orders.application.port.out.geocoding.GeocodeQuery;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.GeoPoint;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

/**
 * Reads the committed list of public Be'er Sheva places, which {@link PublicPlacesListTest} checks and
 * the match-rate measurement sends to Esri. It is public because the measurement sits in the {@code
 * esri} package. This class also cuts each address with {@link AddressDetails} for the measurement,
 * so that {@code AddressDetails} stays package-private.
 */
public final class PublicPlaces {

    /** The list's folder and name on the test classpath, and below {@code src/test/resources}. */
    public static final String LIST = "/orders/geocoding/beer-sheva-public-places.csv";

    /** What a second or third row of a place adds to its ID, as in {@code BS-002-3}. */
    private static final Pattern ROW_SUFFIX = Pattern.compile("(?<=-\\d{3})-\\d$");

    /** The mark normalization writes every apostrophe and geresh it keeps as (FR-398). */
    private static final String GERESH = "׳";

    private static final String HEBREW = "he";
    private static final String LATIN = "latin";

    private PublicPlaces() {}

    /**
     * A place, as its source names it: one place written in two ways is two rows.
     *
     * @param source the dataset its location comes from
     * @param sourceRef its record there
     */
    public record Place(String source, String sourceRef) {}

    /**
     * One way of writing one place's address, with the place's known location.
     *
     * @param id the row's ID, such as {@code BS-002-2}
     * @param address the address as a dispatcher would type it
     * @param script {@code he}, {@code ar} or {@code latin}
     * @param location where the place is, by its source
     * @param place the place itself
     */
    public record Row(String id, String address, String script, GeoPoint location, Place place) {

        private static Row of(CSVRecord record) {
            return new Row(
                    record.get("id"),
                    record.get("address"),
                    record.get("script"),
                    GeoPoint.of(
                            Double.parseDouble(record.get("latitude")), Double.parseDouble(record.get("longitude"))),
                    new Place(record.get("source"), record.get("source_ref")));
        }

        /**
         * The address as the product keeps it.
         *
         * @return the normalized address
         */
        public NormalizedAddress normalized() {
            return NormalizedAddress.of(Address.of(address));
        }

        /**
         * The text the product would send a geocoder: normalized, then cut of its door details.
         *
         * @return the query
         * @throws java.util.NoSuchElementException when the address holds nothing but door details
         */
        public GeocodeQuery query() {
            return AddressDetails.withoutDoorDetails(normalized()).orElseThrow();
        }

        /**
         * The ID its place's rows share, such as {@code BS-002}.
         *
         * @return the place's ID
         */
        public String placeId() {
            return ROW_SUFFIX.matcher(id).replaceFirst("");
        }

        /**
         * Whether this is its place's one row for the rate per place, the Hebrew one without a suffix.
         *
         * @return true for one row of each place
         */
        public boolean isFirstOfItsPlace() {
            return id.equals(placeId());
        }

        /**
         * Whether this is a second Hebrew spelling of its place's address, which FR-140 is judged by.
         *
         * @return true for a Hebrew row that isn't its place's first
         */
        public boolean isSpelledAnotherWay() {
            return script.equals(HEBREW) && !isFirstOfItsPlace();
        }

        /**
         * Whether the address names a house, and so one point rather than a whole street.
         *
         * @return true when it holds a number
         */
        public boolean namesAHouse() {
            return address.chars().anyMatch(Character::isDigit);
        }

        /**
         * Whether normalization keeps an apostrophe or a geresh of the address, which ends its word.
         *
         * @return true when the normalized text holds one
         */
        public boolean keepsAGeresh() {
            return normalized().text().contains(GERESH);
        }

        /**
         * The house number of the row's location, as its script writes it; empty for a place's own
         * point.
         */
        Optional<String> houseNumber() {
            String[] streetAndNumber = place.sourceRef().split("/");
            if (streetAndNumber.length < 2) {
                return Optional.empty();
            }
            String number = streetAndNumber[1];
            return Optional.of(script.equals(LATIN) ? number.replace('א', 'A').replace('ב', 'B') : number);
        }
    }

    /**
     * Reads the list.
     *
     * @return its rows, in the file's order
     * @throws UncheckedIOException when the file can't be read
     */
    public static List<Row> read() {
        CSVFormat format = CSVFormat.DEFAULT
                .builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .get();
        try (InputStream file = Objects.requireNonNull(PublicPlaces.class.getResourceAsStream(LIST), LIST);
                Reader text = new InputStreamReader(file, StandardCharsets.UTF_8);
                CSVParser parser = format.parse(text)) {
            return parser.stream().map(Row::of).toList();
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }
}
