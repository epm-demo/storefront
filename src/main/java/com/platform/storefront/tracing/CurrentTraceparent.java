package com.platform.storefront.tracing;

import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import java.util.HashMap;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CurrentTraceparent {

    private static final String TRACEPARENT_HEADER = "traceparent";

    private final Tracer tracer;
    private final Propagator propagator;

    public Optional<String> value() {
        var context = tracer.currentTraceContext().context();
        if (context == null) {
            return Optional.empty();
        }
        var carrier = new HashMap<String, String>();
        propagator.inject(context, carrier, HashMap::put);
        return Optional.ofNullable(carrier.get(TRACEPARENT_HEADER));
    }
}
