package com.platform.storefront.config.security;

import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;

final class ActuatorAccess {

    private static final String READINESS_PATH = "/actuator/health/readiness";
    private static final String ACTUATOR_PATHS = "/actuator/**";

    private ActuatorAccess() {}

    static AuthorizeHttpRequestsConfigurer<?>.AuthorizationManagerRequestMatcherRegistry onlyReadinessOpen(
            AuthorizeHttpRequestsConfigurer<?>.AuthorizationManagerRequestMatcherRegistry requests) {
        return requests.requestMatchers(HttpMethod.GET, READINESS_PATH)
                .permitAll()
                .requestMatchers(ACTUATOR_PATHS)
                .denyAll();
    }
}
