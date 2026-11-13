package com.asyncflow.common.text;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TextsTest {

    @Test
    void nullStaysNull() {
        assertThat(Texts.truncate(null, 10)).isNull();
    }

    @Test
    void textThatFitsIsReturnedUnchanged() {
        assertThat(Texts.truncate("short", 10)).isEqualTo("short");
        assertThat(Texts.truncate("exactly-10", 10)).isEqualTo("exactly-10");
    }

    @Test
    void longerTextIsCutToTheLimitEndingInDots() {
        assertThat(Texts.truncate("abcdefghij", 8)).isEqualTo("abcde...").hasSize(8);
    }
}
