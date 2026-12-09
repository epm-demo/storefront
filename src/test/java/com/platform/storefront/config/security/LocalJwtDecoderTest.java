package com.platform.storefront.config.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Date;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;

class LocalJwtDecoderTest {

    private static final Instant NOW = Instant.parse("2026-03-01T12:00:00Z");
    private static final String SUBJECT = "local-subject-1";
    private static final byte[] UNKNOWN_SECRET = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);

    private final JwtDecoder decoder = new LocalJwtDecoderConfig().jwtDecoder(Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void decode_shouldReturnSubject_whenTokenUnsigned() {
        var token = new PlainJWT(claims(NOW.plusSeconds(60))).serialize();

        var jwt = decoder.decode(token);

        assertThat(jwt.getSubject()).isEqualTo(SUBJECT);
    }

    @Test
    void decode_shouldAcceptToken_whenSignedWithUnknownKey() throws JOSEException {
        var signed = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims(NOW.plusSeconds(60)));
        signed.sign(new MACSigner(UNKNOWN_SECRET));

        var jwt = decoder.decode(signed.serialize());

        assertThat(jwt.getSubject()).isEqualTo(SUBJECT);
    }

    @Test
    void decode_shouldAcceptToken_whenExpirationAbsent() {
        var token = new PlainJWT(new JWTClaimsSet.Builder().subject(SUBJECT).build()).serialize();

        var jwt = decoder.decode(token);

        assertThat(jwt.getExpiresAt()).isNull();
    }

    @Test
    void decode_shouldThrowBadJwt_whenTokenExpired() {
        var token = new PlainJWT(claims(NOW.minusSeconds(1))).serialize();

        assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(BadJwtException.class);
    }

    @Test
    void decode_shouldThrowBadJwt_whenTokenExpiresNow() {
        var token = new PlainJWT(claims(NOW)).serialize();

        assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(BadJwtException.class);
    }

    @Test
    void decode_shouldThrowBadJwt_whenTokenNotJwt() {
        assertThatThrownBy(() -> decoder.decode("not-a-token")).isInstanceOf(BadJwtException.class);
    }

    @Test
    void decode_shouldThrowBadJwt_whenClaimsNotJson() {
        var header = encode("{\"alg\":\"none\"}");
        var token = header + "." + encode("not json") + ".";

        assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(BadJwtException.class);
    }

    private static JWTClaimsSet claims(Instant expiresAt) {
        return new JWTClaimsSet.Builder()
                .subject(SUBJECT)
                .issueTime(Date.from(NOW.minusSeconds(300)))
                .expirationTime(Date.from(expiresAt))
                .build();
    }

    private static String encode(String text) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }
}
