package com.e2d.odin.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.e2d.odin.application.intake.ClassificationProgress;
import com.e2d.odin.application.intake.ClassifyIntake;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class IntakeClassificationSchedulerTest {

    /** La primera pasada se queda sin memoria; las siguientes, no. */
    private static final class OutOfMemoryOnce extends ClassifyIntake {
        int runs;

        OutOfMemoryOnce() {
            super(null, null, Optional.empty(), null, null, null, new ClassificationProgress());
        }

        @Override
        public void execute() {
            if (++runs == 1) {
                throw new OutOfMemoryError("sin memoria");
            }
        }
    }

    @Test
    void anErrorIsLoggedAndTheNextRunStillRuns() {
        OutOfMemoryOnce classify = new OutOfMemoryOnce();
        IntakeClassificationScheduler scheduler = new IntakeClassificationScheduler(classify);

        assertThatCode(scheduler::run).doesNotThrowAnyException();
        scheduler.run();

        assertThat(classify.runs).isEqualTo(2);
    }
}
