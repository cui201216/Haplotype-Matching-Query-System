package com.haplo;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@SpringBootApplication
public class HaploBackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(HaploBackendApplication.class, args);
    }

    @Bean
    public WebMvcConfigurer corsConfigurer() {
        return new WebMvcConfigurer() {
            @Override
            public void addCorsMappings(CorsRegistry registry) {
                registry.addMapping("/**")
                        // 1. 必须使用 allowedOriginPatterns 而不能用 allowedOrigins
                        .allowedOriginPatterns("*")
                        // 2. 明确列出方法
                        .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                        // 3. 允许所有 Header
                        .allowedHeaders("*")
                        // 4. 允许凭证
                        .allowCredentials(true)
                        .maxAge(3600);
            }
        };
    }
}