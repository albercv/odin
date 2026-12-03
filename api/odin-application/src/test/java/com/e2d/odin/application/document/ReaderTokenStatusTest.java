package com.e2d.odin.application.document;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ReaderTokenStatusTest {

    @Test
    void startsAcceptedAndTellsOnlyAboutChanges() {
        ReaderTokenStatus status = new ReaderTokenStatus();
        assertThat(status.rejected()).isFalse();
        assertThat(status.update(false)).isFalse();
        assertThat(status.update(true)).isTrue();
        assertThat(status.update(true)).isFalse();
        assertThat(status.rejected()).isTrue();
        assertThat(status.update(false)).isTrue();
        assertThat(status.rejected()).isFalse();
    }
}
