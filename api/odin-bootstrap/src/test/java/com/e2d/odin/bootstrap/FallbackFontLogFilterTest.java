package com.e2d.odin.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.joran.JoranConfigurator;
import ch.qos.logback.core.spi.FilterReply;
import ch.qos.logback.core.status.Status;
import ch.qos.logback.core.status.StatusUtil;
import org.junit.jupiter.api.Test;

class FallbackFontLogFilterTest {

    private final FallbackFontLogFilter filter = new FallbackFontLogFilter();
    private final Logger logger = new LoggerContext().getLogger("org.apache.pdfbox.pdmodel.font.PDType1Font");

    private FilterReply log(Level level, String format, Object... params) {
        return filter.decide(null, logger, level, format, params, null);
    }

    private FilterReply warn(String format, Object... params) {
        return log(Level.WARN, format, params);
    }

    @Test
    void eachDistinctFallbackFontWarningPassesOnceAndItsRepeatsAreCut() {
        assertThat(warn("Using fallback font LiberationSans for Helvetica")).isEqualTo(FilterReply.NEUTRAL);
        assertThat(warn("Using fallback font LiberationSans for Helvetica")).isEqualTo(FilterReply.DENY);
        assertThat(warn("Using fallback font LiberationSans for Times-Roman")).isEqualTo(FilterReply.NEUTRAL);
    }

    @Test
    void warningsWithParametersAreToldApartByTheirValues() {
        assertThat(warn("Using fallback font {} for {}", "LiberationSans", "Helvetica")).isEqualTo(FilterReply.NEUTRAL);
        assertThat(warn("Using fallback font {} for {}", "LiberationSans", "Arial")).isEqualTo(FilterReply.NEUTRAL);
        assertThat(warn("Using fallback font {} for {}", "LiberationSans", "Helvetica")).isEqualTo(FilterReply.DENY);
    }

    @Test
    void otherMessagesErrorsAndEnabledChecksAreNeverTouched() {
        for (int i = 0; i < 2; i++) {
            assertThat(warn("Otro aviso cualquiera")).isEqualTo(FilterReply.NEUTRAL);
            assertThat(log(Level.ERROR, "Using fallback font LiberationSans for Helvetica")).isEqualTo(FilterReply.NEUTRAL);
            assertThat(log(Level.WARN, null)).isEqualTo(FilterReply.NEUTRAL);
        }
    }

    @Test
    void pastTheCapNewWarningsPassWithoutBeingRemembered() {
        for (int i = 0; i < FallbackFontLogFilter.MAX_MESSAGES; i++) {
            warn("Using fallback font F" + i + " for Helvetica");
        }

        assertThat(warn("Using fallback font Nueva for Helvetica")).isEqualTo(FilterReply.NEUTRAL);
        assertThat(warn("Using fallback font Nueva for Helvetica")).isEqualTo(FilterReply.NEUTRAL);
        assertThat(warn("Using fallback font F0 for Helvetica")).isEqualTo(FilterReply.DENY);
    }

    @Test
    void theLogbackConfigurationOfTheApiInstallsTheFilterWithoutErrors() throws Exception {
        LoggerContext context = new LoggerContext();
        JoranConfigurator configurator = new JoranConfigurator();
        configurator.setContext(context);

        configurator.doConfigure(getClass().getResource("/logback-spring.xml"));

        assertThat(context.getTurboFilterList()).hasAtLeastOneElementOfType(FallbackFontLogFilter.class);
        assertThat(new StatusUtil(context).getHighestLevel(0)).isLessThan(Status.ERROR);
    }
}
