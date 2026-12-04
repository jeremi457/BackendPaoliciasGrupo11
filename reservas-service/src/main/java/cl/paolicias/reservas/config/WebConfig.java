package cl.paolicias.reservas.config;

import cl.paolicias.reservas.security.AdminInterceptor;
import cl.paolicias.reservas.security.PersonalInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {

    private final AdminInterceptor adminInterceptor;
    private final PersonalInterceptor personalInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(adminInterceptor).addPathPatterns("/reservas/todas");
        registry.addInterceptor(personalInterceptor).addPathPatterns("/reservas/agenda");

    }
}