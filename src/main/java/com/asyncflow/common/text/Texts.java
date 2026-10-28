package com.asyncflow.common.text;

/** Small text helpers. */
public final class Texts {

    private Texts() { }

    /** Shortens text to at most max characters, ending with "..." when something was cut (max must be at least 4). */
    public static String truncate(String text, int max) {
        if (text == null || text.length() <= max) {
            return text;
        }
        return text.substring(0, max - 3) + "...";
    }
}
