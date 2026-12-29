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
 * carries them: the flagged customers and a date's orders, and the search of every order, which
 * carries the flags alone.
 */
final class CustomerLocationMapper {

    private CustomerLocationMapper() {}

    /** The point, or null while the location is missing, so the answer leaves it out. */
    static @Nullable GeoPointDto pointOf(Optional<GeoPoint> point) {
        return point.map(p -> new GeoPointDto(p.latitude(), p.longitude())).orElse(null);
    }

    /** The flags, in the domain's order, which the views keep. */
    static Set<AddressFlagDto> flagsOf(Set<AddressFlag> flags) {
        return flags.stream().map(CustomerLocationMapper::dtoOf).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * One flag as the contract names it. The switch is exhaustive, so a flag the domain gains fails
     * the build here until the contract names it too, rather than failing a listing at run time.
     */
    private static AddressFlagDto dtoOf(AddressFlag flag) {
        return switch (flag) {
            case NO_MATCH -> AddressFlagDto.NO_MATCH;
            case PARTIAL_MATCH -> AddressFlagDto.PARTIAL_MATCH;
            case AMBIGUOUS_MATCH -> AddressFlagDto.AMBIGUOUS_MATCH;
            case OUTSIDE_SERVICE_AREA -> AddressFlagDto.OUTSIDE_SERVICE_AREA;
            case FAR_FROM_ROAD -> AddressFlagDto.FAR_FROM_ROAD;
            case CREATED_BY_IMPORT -> AddressFlagDto.CREATED_BY_IMPORT;
        };
    }
}
