package com.dispatchflow.orders.adapter.out.geocoding;

import com.dispatchflow.orders.application.port.out.geocoding.GeocodeQuery;
import com.dispatchflow.orders.domain.NormalizedAddress;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Cuts an address's door details before it is looked up (NFR-288, ADR-173 decision 1): each
 * apartment, floor, entrance or code marker goes together with the one word after it. So the
 * normalized {@code הרצל 30 דירה 4 קוד כניסה 1234 אופקים} is asked as {@code הרצל 30 אופקים}, one
 * building shares one cache entry, and a door code never leaves Israel.
 *
 * <p>It reads the normalized text (FR-398), where every comma and {@code #} is already a space,
 * words are split by one space, Latin is lower case and {@code דיר׳} and {@code כנ׳} are written out.
 * A marker matches only as whole words, so a street whose name holds a marker word keeps it. Where
 * markers overlap, the longest wins: {@code קוד כניסה 1234} cuts all three words, not {@code קוד}
 * and {@code כניסה}. A marker with no word after it stays whole, since there is no detail to cut.
 */
final class AddressDetails {

    /**
     * The markers, as the normalized text writes them, one or two words each. A detail's one word
     * after the marker goes with it: a number, a letter or a code.
     */
    private static final List<List<String>> MARKERS = List.of(
            List.of("קוד", "כניסה"),
            List.of("קוד", "דלת"),
            List.of("דירה"),
            List.of("קומה"),
            List.of("כניסה"),
            List.of("קוד"),
            List.of("entrance", "code"),
            List.of("door", "code"),
            List.of("apartment"),
            List.of("apt"),
            List.of("flat"),
            List.of("floor"),
            List.of("entrance"),
            List.of("code"));

    /** The markers, longest first, so an overlap is settled in the longest one's favour. */
    private static final List<List<String>> LONGEST_FIRST = MARKERS.stream()
            .sorted(Comparator.comparingInt((List<String> marker) -> marker.size())
                    .reversed())
            .toList();

    private static final String SPACE = " ";

    private AddressDetails() {}

    /**
     * Cuts the door details from a normalized address.
     *
     * @param address the normalized address
     * @return the text left to look up, or empty when the address held only door details
     */
    static Optional<GeocodeQuery> withoutDoorDetails(NormalizedAddress address) {
        List<String> words = List.of(address.text().split(SPACE));
        List<String> kept = new ArrayList<>(words.size());
        int at = 0;
        while (at < words.size()) {
            int markerLength = longestMarkerAt(words, at);
            if (markerLength == 0) {
                kept.add(words.get(at));
                at++;
            } else if (at + markerLength < words.size()) {
                at += markerLength + 1;
            } else {
                kept.addAll(words.subList(at, at + markerLength));
                at += markerLength;
            }
        }
        String text = String.join(SPACE, kept);
        return text.isEmpty() ? Optional.empty() : Optional.of(new GeocodeQuery(text));
    }

    /** The number of words of the longest marker that starts at {@code at}, or 0 for none. */
    private static int longestMarkerAt(List<String> words, int at) {
        return LONGEST_FIRST.stream()
                .filter(marker -> at + marker.size() <= words.size()
                        && words.subList(at, at + marker.size()).equals(marker))
                .mapToInt(List::size)
                .findFirst()
                .orElse(0);
    }
}
