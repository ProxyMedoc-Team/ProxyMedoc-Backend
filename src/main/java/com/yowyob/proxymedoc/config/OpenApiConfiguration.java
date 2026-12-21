package com.yowyob.proxymedoc.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.context.annotation.Configuration;

/**
 * Documentation Swagger : déclare le jeton « Bearer » pour que le bouton « Authorize » de
 * /swagger-ui.html permette d'appeler les routes protégées avec le jeton reçu de /api/auth/login.
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(title = "ProxyMédoc API", version = "v1"),
        security = @SecurityRequirement(name = "jeton"))
@SecurityScheme(
        name = "jeton",
        type = SecuritySchemeType.HTTP,
        scheme = "bearer",
        bearerFormat = "JWT",
        description = "Collez le « token » renvoyé par POST /api/auth/login (sans « Bearer » ni guillemets).")
public class OpenApiConfiguration {
}
