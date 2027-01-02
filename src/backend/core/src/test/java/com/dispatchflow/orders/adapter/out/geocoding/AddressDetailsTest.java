package com.dispatchflow.orders.adapter.out.geocoding;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.orders.application.port.out.geocoding.GeocodeQuery;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.NormalizedAddress;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** {@link AddressDetails} cuts each marker's detail as ADR-173 decision 1, amended by ADR-205, says. */
class AddressDetailsTest {

    private static Optional<String> cutDoorDetails(String typed) {
        return AddressDetails.withoutDoorDetails(NormalizedAddress.of(Address.of(typed)))
                .map(GeocodeQuery::text);
    }

    @Test
    void GivenAnApartmentAndADoorCode_WhenCut_ThenOnlyTheStreetTheNumberAndTheTownAreLeft() {
        assertThat(cutDoorDetails("הרצל 30 דירה 4 קוד כניסה 1234 אופקים")).contains("הרצל 30 אופקים");
    }

    @Test
    void GivenAnEntranceLetter_WhenCut_ThenTheMarkerAndItsOneWordGo() {
        assertThat(cutDoorDetails("הרצל 30 כניסה ב אופקים")).contains("הרצל 30 אופקים");
    }

    @Test
    void GivenAMarkerWithNoWordAfterIt_WhenCut_ThenItStays() {
        assertThat(cutDoorDetails("הרצל 30 אופקים קומה")).contains("הרצל 30 אופקים קומה");
    }

    @Test
    void GivenATwoWordMarkerWithNoWordAfterIt_WhenCut_ThenBothWordsStay() {
        assertThat(cutDoorDetails("הרצל 30 אופקים קוד כניסה")).contains("הרצל 30 אופקים קוד כניסה");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "הרצל 30 אופקים הקוד",
                "הרצל 30 אופקים והקוד",
                "הרצל 30 אופקים לקודן",
                "הרצל 30 אופקים הקוד כניסה",
                "הרצל 30 אופקים והקוד דלת"
            })
    void GivenACodeMarkerWithAPrefixAndNoWordAfterIt_WhenCut_ThenItStaysAsWritten(String typed) {
        assertThat(cutDoorDetails(typed)).contains(typed);
    }

    @Test
    void GivenAMarkerWordInsideALongerWord_WhenCut_ThenTheStreetNameStays() {
        assertThat(cutDoorDetails("הקומהנה 7 באר שבע")).contains("הקומהנה 7 באר שבע");
        assertThat(cutDoorDetails("floorwood 7 beer sheva")).contains("floorwood 7 beer sheva");
    }

    @Test
    void GivenLatinMarkers_WhenCut_ThenAptFloorAndEntranceGoWithTheOneWordAfterEach() {
        assertThat(cutDoorDetails("Herzl 30, Apt 4, Floor 2, Entrance B, Ofakim"))
                .contains("herzl 30 ofakim");
    }

    @Test
    void GivenALatinEntranceCode_WhenCut_ThenBothMarkerWordsAndTheCodeGo() {
        assertThat(cutDoorDetails("Herzl 30 entrance code 1234 Ofakim")).contains("herzl 30 ofakim");
    }

    @Test
    void GivenAnAbbreviatedApartment_WhenCut_ThenItGoesOnceNormalizationHasExpandedIt() {
        assertThat(cutDoorDetails("הרצל 30 דיר' 4 אופקים")).contains("הרצל 30 אופקים");
    }

    @Test
    void GivenNoMarker_WhenCut_ThenTheTextIsUnchanged() {
        assertThat(cutDoorDetails("Derech Hebron 60, Be'er Sheva")).contains("derech hebron 60 be׳ er sheva");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(
            strings = {
                "קוד כניסה",
                "קוד דלת",
                "קוד",
                "קודן",
                "דירה מספר",
                "קומה מספר",
                "כניסה מספר",
                "דירה מס",
                "קומה מס",
                "כניסה מס",
                "דירה",
                "קומה",
                "כניסה"
            })
    void GivenEachHebrewMarker_WhenCutWithItsNumber_ThenTheMarkerAndTheNumberGo(String marker) {
        assertThat(cutDoorDetails("הרצל 30 " + marker + " 7 אופקים")).contains("הרצל 30 אופקים");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(
            strings = {
                "entrance code",
                "door code",
                "code",
                "apartment no",
                "apt no",
                "flat no",
                "floor no",
                "entrance no",
                "apartment number",
                "apt number",
                "flat number",
                "floor number",
                "entrance number",
                "apartment",
                "apt",
                "flat",
                "floor",
                "entrance"
            })
    void GivenEachLatinMarker_WhenCutWithItsNumber_ThenTheMarkerAndTheNumberGo(String marker) {
        assertThat(cutDoorDetails("Herzl 30 " + marker + " 7 Ofakim")).contains("herzl 30 ofakim");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "הרצל 30, קוד הכניסה: 1234, אופקים | הרצל 30 אופקים",
                "הרצל 30, דירה מס' 4, אופקים | הרצל 30 אופקים",
                "הרצל 30, קוד בניין 1234, אופקים | הרצל 30 אופקים",
                "הרצל 30, קוד לבניין 1234, אופקים | הרצל 30 אופקים",
                "הרצל 30, קוד דלת 1234, אופקים | הרצל 30 אופקים",
                "הרצל 30, קוד 12-34, אופקים | הרצל 30 אופקים",
                "הרצל 30, קוד דלת הוא בערך 1234, אופקים | הרצל 30 אופקים",
                "הרצל 30, קוד כניסה הוא בערך 1234, אופקים | הרצל 30 אופקים",
                "Herzl 30, door code is 1234, Ofakim | herzl 30 ofakim"
            })
    void GivenACodeWithWordsBeforeItsDigits_WhenCut_ThenEveryWordUpToTheDigitsGoes(String typed, String asked) {
        assertThat(cutDoorDetails(typed)).contains(asked);
    }

    @Test
    void GivenACodeWithNoDigitWithinItsWindow_WhenCut_ThenOnlyTheOneWordAfterItGoes() {
        assertThat(cutDoorDetails("הרצל 30 קוד סודי מאוד מאוד 5 אופקים")).contains("הרצל 30 מאוד מאוד 5 אופקים");
    }

    @Test
    void GivenAnEntranceLetterBeforeTheStreet_WhenCut_ThenTheStreetAndItsNumberStay() {
        assertThat(cutDoorDetails("כניסה ב הרצל 30 אופקים")).contains("הרצל 30 אופקים");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "הרצל 30, דירה4, קוד1234, אופקים | הרצל 30 אופקים",
                "הרצל 30 קודן5678 אופקים | הרצל 30 אופקים",
                "Herzl 30 apt4 Ofakim | herzl 30 ofakim"
            })
    void GivenAMarkerStuckToItsNumber_WhenCut_ThenTheWordGoes(String typed, String asked) {
        assertThat(cutDoorDetails(typed)).contains(asked);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {"הרצל 30, קוד12-34, אופקים | הרצל 30 אופקים", "Herzl 30, code12-34, Ofakim | herzl 30 ofakim"})
    void GivenACodeMarkerStuckToASplitCode_WhenCut_ThenEveryPartOfTheCodeGoes(String typed, String asked) {
        assertThat(cutDoorDetails(typed)).contains(asked);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "הרצל 30, אופקים, הקוד: 1234 | הרצל 30 אופקים",
                "הרצל 30, הקוד הוא 1234, אופקים | הרצל 30 אופקים",
                "הרצל 30 דירה 4 וקוד 1234 אופקים | הרצל 30 אופקים",
                "הרצל 30, בקוד 1234, אופקים | הרצל 30 אופקים",
                "הרצל 30, והקוד לדלת: 1234, אופקים | הרצל 30 אופקים",
                "הרצל 30, הקוד1234, אופקים | הרצל 30 אופקים"
            })
    void GivenACodeMarkerAfterAPrefixLetter_WhenCut_ThenTheMarkerAndTheCodeGo(String typed, String asked) {
        assertThat(cutDoorDetails(typed)).contains(asked);
    }

    /** The marker before the code has no detail of its own, so it must not take the code's marker. */
    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "הרצל 30, כניסה: קוד 1234, אופקים | הרצל 30 אופקים",
                "הרצל 30, כניסה הקוד 1234, אופקים | הרצל 30 אופקים",
                "הרצל 30, כניסה קוד12-34, אופקים | הרצל 30 אופקים",
                "הרצל 30, דירה 4 כניסה קוד 1234 אופקים | הרצל 30 אופקים",
                "הרצל 30, דירה מספר, קוד דלת 1234, אופקים | הרצל 30 אופקים",
                "הרצל 30, קומה, קודן: 1234, אופקים | הרצל 30 אופקים",
                "Herzl 30, apt code 1234, Ofakim | herzl 30 ofakim"
            })
    void GivenACodeMarkerRightAfterAnotherMarker_WhenCut_ThenTheCodeGoes(String typed, String asked) {
        assertThat(cutDoorDetails(typed)).contains(asked);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "הרצל 30, כניסה, דירה 4, אופקים | הרצל 30 אופקים",
                "הרצל 30, קומה, דירה4, אופקים | הרצל 30 אופקים",
                "הרצל 30, קודן, כניסה ב, שדרות ירושלים | הרצל 30 שדרות ירושלים",
                "Herzl 30, floor, apt 4, Ofakim | herzl 30 ofakim"
            })
    void GivenTwoMarkersInARow_WhenCut_ThenEachGoesWithItsOwnDetail(String typed, String asked) {
        assertThat(cutDoorDetails(typed)).contains(asked);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {"הר הקודש 5, ירושלים | הר הקודש 5 ירושלים", "בכניסה, הרצל 30, אופקים | בכניסה הרצל 30 אופקים"})
    void GivenAWordThatOnlyLooksLikeAPrefixedMarker_WhenCut_ThenItStays(String typed, String asked) {
        assertThat(cutDoorDetails(typed)).contains(asked);
    }

    @ParameterizedTest
    @ValueSource(strings = {"דירה 4", "קומה 2 כניסה ב"})
    void GivenOnlyDoorDetails_WhenCut_ThenNothingIsLeftToLookUp(String typed) {
        assertThat(cutDoorDetails(typed)).isEmpty();
    }
}
