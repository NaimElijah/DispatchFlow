package com.dispatchflow.orders.adapter.out.geocoding;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.orders.application.port.out.geocoding.GeocodeQuery;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.NormalizedAddress;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AddressDetailsTest {

    private static Optional<String> cut(String typed) {
        return AddressDetails.withoutDoorDetails(NormalizedAddress.of(Address.of(typed)))
                .map(GeocodeQuery::text);
    }

    @Test
    void GivenAnApartmentAndADoorCode_WhenCut_ThenOnlyTheStreetTheNumberAndTheTownAreLeft() {
        assertThat(cut("הרצל 30 דירה 4 קוד כניסה 1234 אופקים")).contains("הרצל 30 אופקים");
    }

    @Test
    void GivenAnEntranceLetter_WhenCut_ThenTheMarkerAndItsOneWordGo() {
        assertThat(cut("הרצל 30 כניסה ב אופקים")).contains("הרצל 30 אופקים");
    }

    @Test
    void GivenAMarkerWithNoWordAfterIt_WhenCut_ThenItStays() {
        assertThat(cut("הרצל 30 אופקים קומה")).contains("הרצל 30 אופקים קומה");
    }

    @Test
    void GivenATwoWordMarkerWithNoWordAfterIt_WhenCut_ThenBothWordsStay() {
        assertThat(cut("הרצל 30 אופקים קוד כניסה")).contains("הרצל 30 אופקים קוד כניסה");
    }

    @Test
    void GivenAMarkerWordInsideALongerWord_WhenCut_ThenTheStreetNameStays() {
        assertThat(cut("הקומהנה 7 באר שבע")).contains("הקומהנה 7 באר שבע");
        assertThat(cut("floorwood 7 beer sheva")).contains("floorwood 7 beer sheva");
    }

    @Test
    void GivenLatinMarkers_WhenCut_ThenAptFloorAndEntranceGoWithTheOneWordAfterEach() {
        assertThat(cut("Herzl 30, Apt 4, Floor 2, Entrance B, Ofakim")).contains("herzl 30 ofakim");
    }

    @Test
    void GivenALatinEntranceCode_WhenCut_ThenBothMarkerWordsAndTheCodeGo() {
        assertThat(cut("Herzl 30 entrance code 1234 Ofakim")).contains("herzl 30 ofakim");
    }

    @Test
    void GivenAnAbbreviatedApartment_WhenCut_ThenItGoesOnceNormalizationHasExpandedIt() {
        assertThat(cut("הרצל 30 דיר' 4 אופקים")).contains("הרצל 30 אופקים");
    }

    @Test
    void GivenNoMarker_WhenCut_ThenTheTextIsUnchanged() {
        assertThat(cut("Derech Hebron 60, Be'er Sheva")).contains("derech hebron 60 be׳ er sheva");
    }

    @ParameterizedTest
    @ValueSource(strings = {"דירה 4", "קומה 2 כניסה ב"})
    void GivenOnlyDoorDetails_WhenCut_ThenNothingIsLeftToLookUp(String typed) {
        assertThat(cut(typed)).isEmpty();
    }
}
