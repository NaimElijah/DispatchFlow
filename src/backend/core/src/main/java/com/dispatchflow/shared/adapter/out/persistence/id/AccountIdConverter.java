package com.dispatchflow.shared.adapter.out.persistence.id;

import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.adapter.out.persistence.StoredValueConverter;
import jakarta.persistence.Converter;
import java.util.UUID;

/**
 * Stores an {@link AccountId} attribute, which refers to an account, as its {@code uuid}. An
 * entity's own key is a plain {@code UUID} field, which no converter touches (ADR-126).
 */
@Converter(autoApply = true)
public final class AccountIdConverter extends StoredValueConverter<AccountId, UUID> {

    /** Creates the converter, which Hibernate does once. */
    public AccountIdConverter() {
        super(AccountId.class, AccountId::value, AccountId::of);
    }
}
