package com.platform.storefront.config.security;

import com.platform.storefront.logging.LogEvent;
import java.time.Clock;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.jwt.JwtDecoder;

@Slf4j
@Configuration
@Profile("local")
public class LocalJwtDecoderConfig {

    @Bean
    public JwtDecoder jwtDecoder(Clock clock) {
        log.atWarn()
                .addKeyValue("event", LogEvent.LOCAL_TOKEN_VALIDATION_DISABLED)
                .log("Token signature and issuer validation is OFF; the caller is resolved from the token subject");
        return new UnsignedJwtDecoder(clock);
    }
}
