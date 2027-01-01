package com.dispatchflow.web;

import java.beans.PropertyEditorSupport;
import java.time.LocalDate;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.InitBinder;

/**
 * Reads the dates, IDs and whole numbers of a path, a query and a header only in the contract's
 * form, and answers 400 {@code WRONG_TYPE} to any other, an empty value included (ADR-212). Spring's
 * own readers also take {@code 2035-05-07Z} as a date, {@code 1-1-1-1-1} as an ID and {@code 0x2A}
 * as a number.
 *
 * <p>{@link ServedJson} does the same for a body.
 */
@ControllerAdvice
class ServedParameters {

    /**
     * Registers the strict readers as editors, not as converters: when a converter refuses a value,
     * Spring tries its own lenient editor of the type next, and an editor registered here is the only
     * reader asked.
     *
     * @param binder the binder of one parameter of one request
     */
    @InitBinder
    void readInTheContractsForm(WebDataBinder binder) {
        binder.registerCustomEditor(LocalDate.class, new ContractFormEditor(ContractForms::parseDate));
        binder.registerCustomEditor(UUID.class, new ContractFormEditor(ContractForms::parseId));
        binder.registerCustomEditor(Integer.class, new ContractFormEditor(ContractForms::parseWholeNumber));
    }

    private static final class ContractFormEditor extends PropertyEditorSupport {

        private final Function<String, ?> form;

        ContractFormEditor(Function<String, ?> form) {
            this.form = form;
        }

        @Override
        public void setAsText(String text) {
            setValue(form.apply(text));
        }
    }
}
