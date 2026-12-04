package com.e2d.odin.application.document;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ReaderAvailabilityTest {

    private final ReaderAvailability availability = new ReaderAvailability();

    @Test
    void rightAfterStartingItIsUnknownAndDoesNotWarn() {
        assertThat(availability.notResponding()).isFalse();
    }

    @Test
    void followsTheLastCheck() {
        availability.record(false);
        assertThat(availability.notResponding()).isTrue();

        availability.record(true);
        assertThat(availability.notResponding()).isFalse();
    }
}
