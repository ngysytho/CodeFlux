package com.codemesh.collaboration.auth;
import java.time.Duration;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import com.codemesh.collaboration.config.GatewayProperties;
import com.codemesh.collaboration.websocket.GatewayException;
@Component
public class JwtVerifier {
    private final NimbusJwtDecoder decoder;
    public JwtVerifier(GatewayProperties properties) throws Exception {
        try(var input=properties.publicKey().getInputStream()) {
            decoder=NimbusJwtDecoder.withPublicKey(RsaKeyConverters.x509().convert(input)).signatureAlgorithm(SignatureAlgorithm.RS256).build();
        }
        OAuth2TokenValidator<Jwt> claims=jwt -> {
            try {
                UUID.fromString(jwt.getSubject());
                if(jwt.getIssuedAt()!=null && jwt.getExpiresAt()!=null && jwt.getAudience().contains(properties.audience()))return OAuth2TokenValidatorResult.success();
            } catch(RuntimeException ignored) {}
            return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
        };
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator(Duration.ZERO),new JwtIssuerValidator(properties.issuer()),claims));
    }
    public Identity verify(String token) {
        if(token==null || token.length()>8192)throw new GatewayException("UNAUTHORIZED",401);
        try {Jwt jwt=decoder.decode(token);Identity identity=new Identity(UUID.fromString(jwt.getSubject()),jwt.getExpiresAt());identity.requireCurrent();return identity;}
        catch(RuntimeException ex){throw new GatewayException("UNAUTHORIZED",401);}
    }
}
