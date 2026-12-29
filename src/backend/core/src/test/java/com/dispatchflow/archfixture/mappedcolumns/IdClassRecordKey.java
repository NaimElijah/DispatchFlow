package com.dispatchflow.archfixture.mappedcolumns;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** {@link IdClassRecord}'s key, as JPA's {@code @IdClass} reads it. */
public class IdClassRecordKey implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private @Nullable String address;
    private @Nullable String provider;

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof IdClassRecordKey that
                && Objects.equals(address, that.address)
                && Objects.equals(provider, that.provider);
    }

    @Override
    public int hashCode() {
        return Objects.hash(address, provider);
    }
}
