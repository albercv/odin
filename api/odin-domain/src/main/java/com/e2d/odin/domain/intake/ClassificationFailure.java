package com.e2d.odin.domain.intake;

import java.time.Instant;

public record ClassificationFailure(ClassificationFailureKind kind, Instant at) {
}
