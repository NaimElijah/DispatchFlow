package com.dispatchflow.access.application.api;

/**
 * The company's default interface language, as other modules see it (FR-125, FR-182, NFR-27,
 * ADR-089): once messages are built, Messaging writes them in it, as its {@code MessageLanguage}.
 * Access's domain keeps its own copy, {@code Language}.
 */
public enum CompanyLanguage {
    /** Hebrew, laid out right to left. */
    HEBREW,
    /** English. */
    ENGLISH
}
