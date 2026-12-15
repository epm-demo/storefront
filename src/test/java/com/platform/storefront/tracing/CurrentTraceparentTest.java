package com.platform.storefront.tracing;

import static com.platform.storefront.fixture.TestTracing.traceparentPatternOf;
import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.fixture.TestTracing;
import io.micrometer.tracing.propagation.Propagator;
import org.junit.jupiter.api.Test;

class CurrentTraceparentTest {

    private final TestTracing tracing = new TestTracing();
    private final CurrentTraceparent currentTraceparent = new CurrentTraceparent(tracing.tracer(),
            tracing.propagator());

    @Test
    void value_shouldReturnW3cTraceparentOfActiveSpan_whenSpanInScope() {
        var span = tracing.startSpan();

        try (var ignored = tracing.tracer().withSpan(span)) {
            assertThat(currentTraceparent.value()).hasValueSatisfying(value -> assertThat(value)
                    .matches(traceparentPatternOf(span)));
        } finally {
            span.end();
        }
    }

    @Test
    void value_shouldReturnEmpty_whenNoSpanActive() {
        assertThat(currentTraceparent.value()).isEmpty();
    }

    @Test
    void value_shouldReturnEmpty_whenSpanEndedAndScopeClosed() {
        var span = tracing.startSpan();
        try (var ignored = tracing.tracer().withSpan(span)) {
            span.end();
        }

        assertThat(currentTraceparent.value()).isEmpty();
    }

    @Test
    void value_shouldReturnEmpty_whenPropagatorWritesNoTraceparent() {
        var withoutW3c = new CurrentTraceparent(tracing.tracer(), Propagator.NOOP);
        var span = tracing.startSpan();

        try (var ignored = tracing.tracer().withSpan(span)) {
            assertThat(withoutW3c.value()).isEmpty();
        } finally {
            span.end();
        }
    }
}
