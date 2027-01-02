package com.dispatchflow.archfixture.alpha.domain.personal;

import com.dispatchflow.shared.PersonalData;

/** ADR-106: a personal class that inherits Object's toString instead of declaring its own. */
public final class UnredactedNote implements PersonalData {

    private final String text;

    /**
     * Creates the note.
     *
     * @param text the note's words
     */
    public UnredactedNote(String text) {
        this.text = text;
    }

    /**
     * Returns the note's words.
     *
     * @return the text
     */
    public String text() {
        return text;
    }
}
