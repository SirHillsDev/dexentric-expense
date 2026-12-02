package com.dexentric.expense.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Adds a "bearerAuth" scheme to the OpenAPI spec. Swagger UI then shows an Authorize button:
 * paste the token from POST /api/auth/login once, and every "Try it out" call sends it.
 */
@Configuration
public class OpenApiConfig {

    // The name used in the Authorize dialog and in the security requirement below.
    static final String BEARER_SCHEME = "bearerAuth";

    @Bean
    OpenAPI expenseOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Expense Approval API")
                        .version("v1")
                        .description("Log in with POST /api/auth/login, copy the token, "
                                + "then click Authorize and paste it (no 'Bearer' prefix needed)."))
                .components(new Components().addSecuritySchemes(BEARER_SCHEME,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")))
                // Applies the scheme to all operations. The login endpoint is public, so it just ignores the header.
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME));
    }
}
