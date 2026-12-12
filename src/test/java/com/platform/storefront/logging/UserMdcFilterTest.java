package com.platform.storefront.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class UserMdcFilterTest {

    private final UserMdcFilter filter = new UserMdcFilter();
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @AfterEach
    void clearState() {
        SecurityContextHolder.clearContext();
        MDC.clear();
    }

    @Test
    void doFilter_shouldPutSubjectInMdcWhileChainRuns_whenJwtAuthenticated() throws Exception {
        authenticateWithJwt("customer-subject");
        var seen = new AtomicReference<String>();

        filter.doFilter(request, response, new MockFilterChain() {
            @Override
            public void doFilter(ServletRequest req, ServletResponse res) {
                seen.set(MDC.get(UserMdcFilter.MDC_KEY));
            }
        });

        assertThat(seen).hasValue("customer-subject");
    }

    @Test
    void doFilter_shouldClearMdc_whenChainThrows() {
        authenticateWithJwt("customer-subject");
        var failingChain = new MockFilterChain() {
            @Override
            public void doFilter(ServletRequest req, ServletResponse res) throws ServletException {
                throw new ServletException("boom");
            }
        };

        assertThatThrownBy(() -> filter.doFilter(request, response, failingChain))
                .isInstanceOf(ServletException.class);

        assertThat(MDC.get(UserMdcFilter.MDC_KEY)).isNull();
    }

    @Test
    void doFilter_shouldPutNothingInMdc_whenUnauthenticated() throws Exception {
        assertThat(mdcSeenByChain()).isNull();
    }

    @Test
    void doFilter_shouldPutNothingInMdc_whenAuthenticationIsNotJwt() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("user", "secret"));

        assertThat(mdcSeenByChain()).isNull();
    }

    private String mdcSeenByChain() throws Exception {
        var seen = new AtomicReference<>("untouched");
        filter.doFilter(request, response, new MockFilterChain() {
            @Override
            public void doFilter(ServletRequest req, ServletResponse res) {
                seen.set(MDC.get(UserMdcFilter.MDC_KEY));
            }
        });
        return seen.get();
    }

    private static void authenticateWithJwt(String subject) {
        var jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject(subject)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }
}
