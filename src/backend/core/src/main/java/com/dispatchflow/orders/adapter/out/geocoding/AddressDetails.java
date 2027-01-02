package com.dispatchflow.orders.adapter.out.geocoding;

import com.dispatchflow.orders.application.port.out.geocoding.GeocodeQuery;
import com.dispatchflow.orders.domain.NormalizedAddress;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Cuts an address's door details before it is looked up (NFR-288, ADR-173 decision 1 as ADR-205
 * and ADR-244 amend it). So the normalized {@code הרצל 30 דירה 4 קוד כניסה 1234 אופקים} is asked as
 * {@code הרצל 30 אופקים}, and one building shares one cache entry. The cut is there so that a door
 * code never leaves Israel, but it finds a code by the marker before it: a code written with no
 * code marker (a word such as {@code קוד}) can still be sent, and so can one whose first digit
 * comes more than {@value #CODE_WINDOW} words after its marker, and a second code after a joining
 * word, as in {@code קוד 1234 או 5678} (#595).
 *
 * <ul>
 *   <li>An apartment, floor or entrance marker goes together with the one word after it: a number or
 *       a letter. A wider cut there would eat the street in {@code כניסה ב הרצל 30}.
 *   <li>A code marker goes together with every word up to and including the first that holds a
 *       digit, within {@value #CODE_WINDOW} words, and the words holding a digit right after that
 *       one, so {@code קוד הכניסה 1234} and {@code קוד 12 34} go whole. With no such word, it goes
 *       with the one word after it, as the others do.
 *   <li>The one word after a marker is never another marker. Of two in a row, the first goes alone
 *       and the second with its own detail, so {@code כניסה קוד 1234} goes whole and never leaves
 *       the code behind.
 *   <li>A code marker's first word may carry one or two of the prefix letters {@code ו}, {@code ה},
 *       {@code ב}, {@code ל} and {@code ש}, so {@code הקוד}, {@code וקוד} and {@code והקוד} are code
 *       markers too. An apartment, floor or entrance marker never takes one: {@code בכניסה הרצל 30}
 *       would lose its street.
 *   <li>A one-word marker stuck to its number, such as {@code דירה4} or {@code הקוד1234}, is one word.
 *       An apartment, floor or entrance one goes alone; a code one goes with the words holding a digit
 *       right after it, so {@code קוד12-34} goes whole.
 * </ul>
 *
 * <p>It reads the normalized text (FR-398), where every punctuation mark but {@code ׳} and {@code
 * ״} is already a space, words are split by one space, Latin is lower case and {@code דיר׳}, {@code
 * כנ׳} and {@code מס׳} are written out. Apart from the prefixed and stuck forms above, a marker
 * matches only a whole word, so a longer word that merely holds one, as in the street name {@code
 * הקומהנה}, stays. Where markers overlap, the longest wins: {@code דירה מספר 4} cuts all three
 * words. A marker with no word after it stays as written, since there is no detail to cut.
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

        int wordCount() {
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
            Marker.place("דירה", "מס"),
            Marker.place("קומה", "מס"),
            Marker.place("כניסה", "מס"),
            Marker.place("דירה"),
            Marker.place("קומה"),
            Marker.place("כניסה"),
            Marker.place("apartment", "no"),
            Marker.place("apt", "no"),
            Marker.place("flat", "no"),
            Marker.place("floor", "no"),
            Marker.place("entrance", "no"),
            Marker.place("apartment", "number"),
            Marker.place("apt", "number"),
            Marker.place("flat", "number"),
            Marker.place("floor", "number"),
            Marker.place("entrance", "number"),
            Marker.place("apartment"),
            Marker.place("apt"),
            Marker.place("flat"),
            Marker.place("floor"),
            Marker.place("entrance"));

    /** The markers, longest first, so an overlap is settled in the longest one's favour. */
    private static final List<Marker> LONGEST_FIRST = MARKERS.stream()
            .sorted(Comparator.comparingInt(Marker::wordCount).reversed())
            .toList();

    /** The Hebrew letters a code marker's first word may carry before it (ADR-205 decision 6). */
    private static final String PREFIX_LETTERS = "והבלש";

    /** The most prefix letters a code marker's first word may carry, as in {@code והקוד}. */
    private static final int MOST_PREFIX_LETTERS = 2;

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
                int markerEnd = at + marker.get().wordCount();
                if (markerEnd == words.size()) {
                    // The address's own words, since a code marker's may carry prefix letters.
                    kept.addAll(words.subList(at, markerEnd));
                    at = markerEnd;
                } else {
                    at = indexAfterDetail(words, markerEnd, marker.get().kind());
                }
            } else if (findKindOfMarkerWithNumber(words.get(at)).isPresent()) {
                at = findKindOfMarkerWithNumber(words.get(at)).get() == Kind.CODE
                        ? indexAfterWordsWithDigits(words, at + 1)
                        : at + 1;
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
                .filter(marker -> at + marker.wordCount() <= words.size()
                        && isFirstWordOf(words.get(at), marker)
                        && words.subList(at + 1, at + marker.wordCount())
                                .equals(marker.words().subList(1, marker.wordCount())))
                .findFirst();
    }

    /** Whether a word is a marker's first word, after a code marker's prefix letters. */
    private static boolean isFirstWordOf(String word, Marker marker) {
        return possibleWordForms(word, marker.kind()).contains(marker.words().getFirst());
    }

    /**
     * The words a word may be, once a code marker's prefix letters are taken off: the word itself, and
     * for a code marker the word without one or two leading prefix letters.
     */
    private static List<String> possibleWordForms(String word, Kind kind) {
        List<String> stems = new ArrayList<>(MOST_PREFIX_LETTERS + 1);
        stems.add(word);
        if (kind == Kind.CODE) {
            for (int prefix = 1; prefix <= MOST_PREFIX_LETTERS && prefix < word.length(); prefix++) {
                if (PREFIX_LETTERS.indexOf(word.charAt(prefix - 1)) < 0) {
                    break;
                }
                stems.add(word.substring(prefix));
            }
        }
        return stems;
    }

    /**
     * Returns the index of the first word after a marker's detail, where {@code from} is the word
     * right after the marker, which must exist. Returns {@code from} itself when another marker
     * starts there, so the first has no detail and the other is read next (ADR-244).
     */
    private static int indexAfterDetail(List<String> words, int from, Kind kind) {
        if (kind == Kind.CODE) {
            int windowEnd = Math.min(words.size(), from + CODE_WINDOW);
            for (int digits = from; digits < windowEnd; digits++) {
                if (holdsADigit(words.get(digits))) {
                    return indexAfterWordsWithDigits(words, digits + 1);
                }
            }
        }
        boolean isAnotherMarker = longestMarkerAt(words, from).isPresent()
                || findKindOfMarkerWithNumber(words.get(from)).isPresent();
        return isAnotherMarker ? from : from + 1;
    }

    /** Returns the index after the run of words holding a digit that starts at {@code from}. */
    private static int indexAfterWordsWithDigits(List<String> words, int from) {
        int end = from;
        while (end < words.size() && holdsADigit(words.get(end))) {
            end++;
        }
        return end;
    }

    /**
     * Finds the kind of marker in a word that is a one-word marker with its number stuck to it,
     * such as {@code apt4} or {@code הקוד1234}. Empty when the word isn't one.
     */
    private static Optional<Kind> findKindOfMarkerWithNumber(String word) {
        return MARKERS.stream()
                .filter(marker -> marker.wordCount() == 1)
                .filter(marker -> possibleWordForms(word, marker.kind()).stream()
                        .anyMatch(stem -> {
                            String first = marker.words().getFirst();
                            return stem.length() > first.length()
                                    && stem.startsWith(first)
                                    && Character.isDigit(stem.charAt(first.length()));
                        }))
                .map(Marker::kind)
                .findFirst();
    }

    private static boolean holdsADigit(String word) {
        return word.chars().anyMatch(Character::isDigit);
    }
}
