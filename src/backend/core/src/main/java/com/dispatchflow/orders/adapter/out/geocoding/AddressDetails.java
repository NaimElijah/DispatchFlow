package com.dispatchflow.orders.adapter.out.geocoding;

import com.dispatchflow.orders.application.port.out.geocoding.GeocodeQuery;
import com.dispatchflow.orders.domain.NormalizedAddress;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Cuts an address's door details before it is looked up (NFR-288, ADR-173 decision 1 as ADR-205
 * amends it). So the normalized {@code הרצל 30 דירה 4 קוד כניסה 1234 אופקים} is asked as {@code הרצל
 * 30 אופקים}, one building shares one cache entry, and a door code never leaves Israel.
 *
 * <ul>
 *   <li>An apartment, floor or entrance marker goes together with the one word after it: a number or
 *       a letter. A wider cut there would eat the street in {@code כניסה ב הרצל 30}.
 *   <li>A code marker goes together with every word up to and including the first that holds a
 *       digit, within {@value #CODE_WINDOW} words, and the words holding a digit right after that
 *       one, so {@code קוד הכניסה 1234} and {@code קוד 12 34} go whole. With no such word, it goes
 *       with the one word after it, as the others do.
 *   <li>A one-word marker stuck to its number, such as {@code דירה4} or {@code קוד1234}, is one word,
 *       and goes alone.
 * </ul>
 *
 * <p>It reads the normalized text (FR-398), where every punctuation mark is already a space, words
 * are split by one space, Latin is lower case and {@code דיר׳}, {@code כנ׳} and {@code מס׳} are
 * written out. A marker matches only as whole words, so a street whose name holds a marker word keeps
 * it. Where markers overlap, the longest wins: {@code דירה מספר 4} cuts all three words. A marker
 * with no word after it stays whole, since there is no detail to cut.
 */
final class AddressDetails {

    /** How many words after a code marker may hold the code's first digit (ADR-205). */
    static final int CODE_WINDOW = 3;

    /** What a marker's detail is, which says how far its cut reaches. */
    private enum Kind {
        /** An apartment, floor or entrance: the one word after the marker. */
        PLACE,
        /** A code: up to its digits, within {@link #CODE_WINDOW} words. */
        CODE
    }

    private record Marker(List<String> words, Kind kind) {

        static Marker place(String... words) {
            return new Marker(List.of(words), Kind.PLACE);
        }

        static Marker code(String... words) {
            return new Marker(List.of(words), Kind.CODE);
        }

        int length() {
            return words.size();
        }
    }

    /** The markers, as the normalized text writes them, one or two words each. */
    private static final List<Marker> MARKERS = List.of(
            Marker.code("קוד", "כניסה"),
            Marker.code("קוד", "דלת"),
            Marker.code("קוד"),
            Marker.code("קודן"),
            Marker.code("entrance", "code"),
            Marker.code("door", "code"),
            Marker.code("code"),
            Marker.place("דירה", "מספר"),
            Marker.place("קומה", "מספר"),
            Marker.place("כניסה", "מספר"),
            Marker.place("דירה"),
            Marker.place("קומה"),
            Marker.place("כניסה"),
            Marker.place("apartment", "no"),
            Marker.place("apt", "no"),
            Marker.place("floor", "no"),
            Marker.place("apartment"),
            Marker.place("apt"),
            Marker.place("flat"),
            Marker.place("floor"),
            Marker.place("entrance"));

    /** The markers, longest first, so an overlap is settled in the longest one's favour. */
    private static final List<Marker> LONGEST_FIRST = MARKERS.stream()
            .sorted(Comparator.comparingInt(Marker::length).reversed())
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
            Optional<Marker> marker = longestMarkerAt(words, at);
            if (marker.isPresent()) {
                int detailEnd = detailEnd(
                        words, at + marker.get().length(), marker.get().kind());
                if (detailEnd == at + marker.get().length()) {
                    kept.addAll(marker.get().words());
                }
                at = detailEnd;
            } else if (stuckToItsNumber(words.get(at))) {
                at++;
            } else {
                kept.add(words.get(at));
                at++;
            }
        }
        String text = String.join(SPACE, kept);
        return text.isEmpty() ? Optional.empty() : Optional.of(new GeocodeQuery(text));
    }

    /** The longest marker that starts at {@code at}. */
    private static Optional<Marker> longestMarkerAt(List<String> words, int at) {
        return LONGEST_FIRST.stream()
                .filter(marker -> at + marker.length() <= words.size()
                        && words.subList(at, at + marker.length()).equals(marker.words()))
                .findFirst();
    }

    /**
     * Where a marker's detail ends, the marker ending at {@code from}: {@code from} itself when no word
     * follows it, so the marker stays.
     */
    private static int detailEnd(List<String> words, int from, Kind kind) {
        if (from == words.size()) {
            return from;
        }
        if (kind == Kind.CODE) {
            int windowEnd = Math.min(words.size(), from + CODE_WINDOW);
            for (int digits = from; digits < windowEnd; digits++) {
                if (holdsADigit(words.get(digits))) {
                    int end = digits + 1;
                    while (end < words.size() && holdsADigit(words.get(end))) {
                        end++;
                    }
                    return end;
                }
            }
        }
        return from + 1;
    }

    /** Whether a word is a one-word marker with its number written right after it, such as {@code apt4}. */
    private static boolean stuckToItsNumber(String word) {
        return MARKERS.stream()
                .filter(marker -> marker.length() == 1)
                .map(marker -> marker.words().getFirst())
                .anyMatch(marker -> word.length() > marker.length()
                        && word.startsWith(marker)
                        && Character.isDigit(word.charAt(marker.length())));
    }

    private static boolean holdsADigit(String word) {
        return word.chars().anyMatch(Character::isDigit);
    }
}
