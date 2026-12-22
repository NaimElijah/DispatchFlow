package com.dispatchflow.orders.adapter.in.web;

import com.dispatchflow.orders.domain.AddressFlag;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.adapter.in.web.model.AddressFlagDto;
import com.dispatchflow.shared.adapter.in.web.model.GeoPointDto;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Writes a customer's point and flags as the contract's types, for every answer of this module that
 * carries them: the flagged customers and a date's orders.
 */
final class CustomerLocationMapper {

    private CustomerLocationMapper() {}

    /** The point, or null while the location is missing, so the answer leaves it out. */
    static @Nullable GeoPointDto pointOf(Optional<GeoPoint> point) {
        return point.map(p -> new GeoPointDto(p.latitude(), p.longitude())).orElse(null);
    }

    /** The flags, in the domain's order, which the views keep; the contract's enum names each one. */
    static Set<AddressFlagDto> flagsOf(Set<AddressFlag> flags) {
        return flags.stream()
                .map(flag -> AddressFlagDto.fromValue(flag.name()))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
