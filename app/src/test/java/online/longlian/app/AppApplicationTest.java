package online.longlian.app;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.boot.SpringApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class AppApplicationTest {

    @Test
    void shouldNotEnableSpringCacheOnApplicationEntry() {
        assertThat(AppApplication.class.isAnnotationPresent(EnableCaching.class)).isFalse();
    }

    @Test
    void shouldConfigureInheritableSecurityContextAndRunSpringApplication() {
        String[] args = {"--spring.profiles.active=test"};
        ConfigurableApplicationContext context = mock(ConfigurableApplicationContext.class);
        AtomicReference<String[]> capturedArgs = new AtomicReference<>();
        AtomicReference<String> strategyAtLaunch = new AtomicReference<>();
        SecurityContextHolderStrategy previousStrategy = SecurityContextHolder.getContextHolderStrategy();
        try (MockedStatic<SpringApplication> springApplication = Mockito.mockStatic(SpringApplication.class)) {
            springApplication.when(() -> SpringApplication.run(AppApplication.class, args))
                    .thenAnswer(invocation -> {
                        strategyAtLaunch.set(SecurityContextHolder.getContextHolderStrategy().getClass().getSimpleName());
                        capturedArgs.set((String[]) invocation.getRawArguments()[1]);
                        return context;
                    });

            AppApplication.main(args);

            assertThat(strategyAtLaunch.get()).isEqualTo("InheritableThreadLocalSecurityContextHolderStrategy");
            assertThat(capturedArgs.get()).isSameAs(args);
        } finally {
            SecurityContextHolder.clearContext();
            SecurityContextHolder.setContextHolderStrategy(previousStrategy);
        }
    }
}
