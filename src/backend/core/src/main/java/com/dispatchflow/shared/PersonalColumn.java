package com.dispatchflow.shared;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks an entity attribute whose columns hold personal data, so the data inventory's list of them
 * can be checked against the mapping (NFR-72, NFR-261, ADR-075, ADR-181).
 *
 * <p>Once the command that exports, corrects or anonymizes a person's data on request (NFR-49) is
 * built, it finds that person's columns through the list, so a personal column left unmarked
 * would be missed. Retention doesn't read the list: where an aggregate is anonymized or erased in
 * place, its own method clears its personal columns, and must clear a new one too (NFR-260).
 *
 * <p>It goes on the field that maps the columns, in a domain class or a persistence adapter's
 * stored class alike. A mark on an embedded value covers each of its columns. A mark on a
 * collection covers its elements' columns, but not the columns that tie an element to its owner or
 * keep its place. Its name differs from {@link PersonalData}'s, which marks a personal value's type:
 * an attribute of such a type must carry it, unless it holds the company's own data, as a depot's
 * location does, and so must a column that holds personal data in a plain type, such as a reply's
 * text or the account that set an email (ADR-181).
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface PersonalColumn {}
