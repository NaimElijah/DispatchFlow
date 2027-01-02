package com.dispatchflow.shared;

import com.dispatchflow.shared.SharedKernelError.InvalidPhoneNumber;
import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberFormat;
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberType;
import com.google.i18n.phonenumbers.Phonenumber;
import java.util.Objects;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * A phone number in international form, E.164 (FR-377). Entered or imported text is read as an
 * Israeli number unless it starts with a country code, and is stored normalized, so {@code
 * 052-345-6789} and {@code +972523456789} are equal.
 *
 * <p>It is a class rather than a record so there are exactly two ways in: {@link #parse} checks
 * the number against libphonenumber's metadata, and {@link #ofStored} checks only E.164 syntax. A
 * later metadata release that stops accepting a range then refuses new input, but never stops a
 * stored customer from loading.
 *
 * <p>A phone number is personal data: {@link #toString()} hides it, and a refusal names no number,
 * so neither can carry it into a log.
 */
public final class PhoneNumber implements PersonalData {

    private static final String ISRAEL = "IL";
    private static final PhoneNumberUtil PHONE_NUMBERS = PhoneNumberUtil.getInstance();
    private static final Pattern E164 = Pattern.compile("\\+[1-9][0-9]{1,14}");

    private final String e164;

    private PhoneNumber(String e164) {
        this.e164 = e164;
    }

    /**
     * Reads a phone number as entered or imported (FR-377).
     *
     * @param text the number, in national or international form
     * @return the number, normalized to E.164
     * @throws RuleViolation with {@link InvalidPhoneNumber} when the text holds a letter or an
     *     extension, or is not a valid number
     */
    public static PhoneNumber parse(String text) {
        Objects.requireNonNull(text, "text");
        // libphonenumber reads letters as keypad digits, so 052-FLOWERS would become a real number.
        if (text.codePoints().anyMatch(Character::isLetter)) {
            throw new RuleViolation(new InvalidPhoneNumber());
        }
        Phonenumber.PhoneNumber number;
        try {
            number = PHONE_NUMBERS.parse(text, ISRAEL);
        } catch (NumberParseException notANumber) {
            // The cause is dropped on purpose: its message may quote the text, which is personal
            // data.
            throw new RuleViolation(new InvalidPhoneNumber());
        }
        // An extension would be dropped from the E.164 form, so a number that has one is refused.
        if (!PHONE_NUMBERS.isValidNumber(number) || number.hasExtension()) {
            throw new RuleViolation(new InvalidPhoneNumber());
        }
        return new PhoneNumber(PHONE_NUMBERS.format(number, PhoneNumberFormat.E164));
    }

    /**
     * Rebuilds a stored number, checking only that it is E.164 text.
     *
     * @param e164 the stored number, such as {@code +972523456789}
     * @return the number
     * @throws StoredStateInvalid when the text is not E.164
     */
    public static PhoneNumber ofStored(String e164) {
        Objects.requireNonNull(e164, "e164");
        if (!E164.matcher(e164).matches()) {
            throw new StoredStateInvalid(PhoneNumber.class, "the stored number is not E.164");
        }
        return new PhoneNumber(e164);
    }

    /**
     * The digits a customer or order search looks for inside the stored E.164 phone (FR-134,
     * FR-259). It owns how a typed number maps to E.164's digits (ADR-063), beside {@link #parse}.
     *
     * <p>A text that holds a letter is never a phone search, so a name or address search that
     * happens to hold a digit does not match every phone; it answers the empty string. Otherwise it
     * keeps the digits and drops a leading international {@code 00} prefix, or else a leading
     * national {@code 0}, and nothing more. So {@code 052-765-4321} gives {@code 527654321}, {@code
     * +972 52 765 4321} gives {@code 972527654321}, {@code 00972-52-765-4321} gives {@code
     * 972527654321} and a fragment {@code 0123} gives {@code 123}.
     *
     * <p>The stored E.164 text has no national {@code 0}, so dropping it lets a number typed the
     * Israeli way match. The search matches the digits anywhere in the stored number, so the end of
     * a number finds it too, and so does any other number that holds the same digits.
     *
     * @param typed the search text as the dispatcher typed it
     * @return the digits to match, with any leading {@code 00} or {@code 0} dropped, or empty when
     *     the text holds a letter or no digit
     */
    public static String searchDigitsOf(String typed) {
        Objects.requireNonNull(typed, "typed");
        if (typed.codePoints().anyMatch(Character::isLetter)) {
            return "";
        }
        String digits = typed.replaceAll("\\D", "");
        if (digits.startsWith("00")) {
            return digits.substring(2);
        }
        if (digits.startsWith("0")) {
            return digits.substring(1);
        }
        return digits;
    }

    /**
     * The number in E.164 form.
     *
     * @return the number, such as {@code +972523456789}
     */
    public String e164() {
        return e164;
    }

    /**
     * Whether this is an Israeli mobile number.
     *
     * @return {@code true} for an Israeli mobile number; {@code false} for any other, and for a
     *     stored number the current metadata can't classify
     */
    public boolean isIsraeliMobile() {
        Phonenumber.PhoneNumber number;
        try {
            number = PHONE_NUMBERS.parse(e164, ISRAEL);
        } catch (NumberParseException unclassifiable) {
            // A stored number the current metadata can't read is not classed as mobile; it still loads.
            return false;
        }
        return ISRAEL.equals(PHONE_NUMBERS.getRegionCodeForNumber(number))
                && PHONE_NUMBERS.getNumberType(number) == PhoneNumberType.MOBILE;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof PhoneNumber that && e164.equals(that.e164);
    }

    @Override
    public int hashCode() {
        return e164.hashCode();
    }

    /**
     * A form that hides the number, because a phone number is personal data.
     *
     * @return {@code PhoneNumber[redacted]}
     */
    @Override
    public String toString() {
        return "PhoneNumber[redacted]";
    }
}
