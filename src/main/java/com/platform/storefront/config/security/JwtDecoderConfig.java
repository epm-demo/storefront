package com.platform.storefront.config.security;

import com.platform.storefront.config.aws.AwsTimeoutProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.web.client.RestOperations;
import org.springframework.web.client.RestTemplate;

@Configuration
@Profile("!local")
public class JwtDecoderConfig {

    private static final String TOKEN_USE_CLAIM = "token_use";
    private static final String ACCESS_TOKEN_USE = "access";

    @Bean
    public JwtDecoder jwtDecoder(SecurityProperties properties, AwsTimeoutProperties timeouts) {
        var decoder = NimbusJwtDecoder.withJwkSetUri(properties.jwkSetUri())
                .restOperations(jwkSetClient(timeouts))
                .build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(properties.issuerUri()),
                accessTokenUseValidator()));
        return decoder;
    }

    private static RestOperations jwkSetClient(AwsTimeoutProperties timeouts) {
        var requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(timeouts.connectionTimeout());
        requestFactory.setReadTimeout(timeouts.apiCallAttemptTimeout());
        return new RestTemplate(requestFactory);
    }

    private static OAuth2TokenValidator<Jwt> accessTokenUseValidator() {
        return new JwtClaimValidator<String>(TOKEN_USE_CLAIM, ACCESS_TOKEN_USE::equals);
    }
}
