package com.platform.storefront.config.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.platform.storefront.support.IntegrationTest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@DirtiesContext
class JwkSetUnavailableIT extends IntegrationTest {

    private static final ServerSocket SILENT_JWK_SET_SERVER = silentServer();
    private static final String ISSUER = "https://issuer.example.test/pool";
    private static final Duration RESPONSE_BOUND = Duration.ofSeconds(8);
    private static final String UNAVAILABLE_DETAIL = "A service the storefront depends on is unavailable. Try again later.";

    @DynamicPropertySource
    static void silentJwkSet(DynamicPropertyRegistry registry) {
        registry.add("storefront.security.jwk-set-uri",
                () -> "http://127.0.0.1:" + SILENT_JWK_SET_SERVER.getLocalPort() + "/.well-known/jwks.json");
    }

    @AfterAll
    static void stopSilentServer() throws IOException {
        SILENT_JWK_SET_SERVER.close();
    }

    @Test
    void listFolders_shouldAnswer503ProblemInBoundedTime_whenJwkSetNeverAnswers() throws JOSEException {
        var token = signedToken(new RSASSASigner(new RSAKeyGenerator(2048).keyID("test-key").generate()),
                JWSAlgorithm.RS256);
        var started = System.nanoTime();

        var result = listFoldersWith(token);

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(RESPONSE_BOUND);
        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(result.getResponse().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        assertThat(body(result).get("detail").asString()).isEqualTo(UNAVAILABLE_DETAIL);
    }

    @Test
    void listFolders_shouldAnswer401_whenTokenNotAJwt() {
        var result = listFoldersWith("not-a-jwt");

        assertInvalidTokenChallenge(result);
    }

    @Test
    void listFolders_shouldAnswer401_whenTokenSignedWithUnexpectedAlgorithm() throws JOSEException {
        var token = signedToken(new MACSigner(new byte[32]), JWSAlgorithm.HS256);

        var result = listFoldersWith(token);

        assertInvalidTokenChallenge(result);
    }

    private static void assertInvalidTokenChallenge(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE))
                .startsWith("Bearer")
                .contains("error=\"invalid_token\"");
    }

    private MvcTestResult listFoldersWith(String token) {
        return mvc.get().uri("/folders").header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange();
    }

    private static String signedToken(JWSSigner signer, JWSAlgorithm algorithm) throws JOSEException {
        var claims = new JWTClaimsSet.Builder()
                .subject(UUID.randomUUID().toString())
                .issuer(ISSUER)
                .claim("token_use", "access")
                .expirationTime(Date.from(Instant.now().plus(Duration.ofMinutes(5))))
                .build();
        var jwt = new SignedJWT(new JWSHeader.Builder(algorithm).keyID("test-key").build(), claims);
        jwt.sign(signer);
        return jwt.serialize();
    }

    private static ServerSocket silentServer() {
        try {
            return new ServerSocket(0);
        } catch (IOException e) {
            throw new UncheckedIOException("No free local port for the silent JWK set server", e);
        }
    }
}
