package online.longlian.app.common.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.properties.LonglianProperties;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import java.util.List;

@Configuration
@RequiredArgsConstructor
public class SwaggerConfig {
    private final LonglianProperties longlianProperties;

    /**
     * 自定义 OpenAPI 文档信息
     */
    @Bean
    public OpenAPI customOpenAPI() {
        // 1. 定义安全方案（Token 请求头）
        Components components = new Components()
                .addSecuritySchemes("Authorization",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("Bearer")
                                .bearerFormat("JWT")
                                .in(SecurityScheme.In.HEADER)
                                .name("Authorization")
                )
                .addSecuritySchemes("XApiKey",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.HEADER)
                                .name("X-Api-Key")
                );
        return new OpenAPI()
                .info(new Info()
                        .title("龙联 OA 接口文档")
                        .description("龙联 OA REST API 文档")
                        .version("v1.0.0")
                        .contact(new Contact().name("longlian")))
                .servers(List.of(new Server()
                        .url(longlianProperties.getServerUrl())
                        .description("Configured server URL")))
                .components(components)
                // 全局启用 Token 授权（所有接口默认携带 Token 请求头）
                .addSecurityItem(new SecurityRequirement().addList("Authorization"));

    }

    @Bean
    public GroupedOpenApi adminApi() {
        return GroupedOpenApi.builder()
                .group("管理端") // 分组名称
                .packagesToScan("online.longlian.app.controller.admin")
                .build();
    }

    @Bean
    public GroupedOpenApi appApi() {
        return GroupedOpenApi.builder()
                .group("用户端")
                .packagesToScan("online.longlian.app.controller.app")
                .build();
    }

    @Bean
    public GroupedOpenApi orgAdminApi() {
        return GroupedOpenApi.builder()
                .group("组织管理端")
                .packagesToScan("online.longlian.app.controller.orgadmin")
                .build();
    }

    @Bean
    public GroupedOpenApi commonApi() {
        return GroupedOpenApi.builder()
                .group("公共端")
                .packagesToScan("online.longlian.app.controller.common")
                .build();
    }

    /**
     * 开放接口分组：密钥认证，独立于站内 Bearer JWT。
     */
    @Bean
    public GroupedOpenApi openApi() {
        return GroupedOpenApi.builder()
                .group("开放接口")
                .packagesToScan("online.longlian.app.controller.open")
                .addOpenApiCustomizer(openApi -> {
                    openApi.info(new Info()
                            .title("龙联 OA 开放接口 (OpenAPI v1)")
                            .description("面向外部集成的成员侧开放接口：统一通过 X-Api-Key 认证，"
                                    + "写接口必填 X-Idempotency-Key 幂等键，响应统一使用 Result 信封（code=0 成功）。"
                                    + "限流信息通过 X-RateLimit-Limit / X-RateLimit-Remaining / Retry-After 响应头返回。")
                            .version("v1")
                            .contact(new Contact().name("longlian")));
                    openApi.setSecurity(List.of(new SecurityRequirement().addList("XApiKey")));
                    if (openApi.getComponents() != null && openApi.getComponents().getSecuritySchemes() != null) {
                        openApi.getComponents().getSecuritySchemes().remove("Authorization");
                    }
                })
                .build();
    }
}