package com.platform.storefront.config.security;

import com.nimbusds.jwt.JWT;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.JWTParser;
import java.text.ParseException;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.MappedJwtClaimSetConverter;

@RequiredArgsConstructor
class UnsignedJwtDecoder implements JwtDecoder {

    private static final Converter<Map<String, Object>, Map<String, Object>> CLAIM_CONVERTER = MappedJwtClaimSetConverter
            .withDefaults(Map.of());

    private final Clock clock;

    @Override
    public Jwt decode(String token) throws BadJwtException {
        var parsed = parse(token);
        var claims = claimsOf(parsed);
        rejectIfExpired(claims);
        return build(token, parsed, claims);
    }

    private static Jwt build(String token, JWT parsed, JWTClaimsSet claims) {
        try {
            var converted = CLAIM_CONVERTER.convert(claims.getClaims());
            return Jwt.withTokenValue(token)
                    .headers(headers -> headers.putAll(parsed.getHeader().toJSONObject()))
                    .claims(target -> target.putAll(converted))
                    .build();
        } catch (IllegalArgumentException exception) {
            throw new BadJwtException("The token claims are invalid", exception);
        }
    }

    private static JWT parse(String token) {
        try {
            return JWTParser.parse(token);
        } catch (ParseException exception) {
            throw new BadJwtException("The token cannot be parsed", exception);
        }
    }

    private static JWTClaimsSet claimsOf(JWT parsed) {
        try {
            return parsed.getJWTClaimsSet();
        } catch (ParseException exception) {
            throw new BadJwtException("The token claims cannot be parsed", exception);
        }
    }

    private void rejectIfExpired(JWTClaimsSet claims) {
        var expiresAt = Optional.ofNullable(claims.getExpirationTime());
        if (expiresAt.isPresent() && !expiresAt.get().toInstant().isAfter(clock.instant())) {
            throw new BadJwtException("The token is expired");
        }
    }
}
