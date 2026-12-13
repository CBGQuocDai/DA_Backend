package com.backend.infrastructure.security;

import com.backend.application.adapter.security.TokenProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;
import java.util.Map;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final TokenProvider tokenProvider;
    private final ObjectMapper objectMapper = new ObjectMapper();

    // Danh sách origin cách nhau bởi dấu phẩy, cấu hình qua CORS_ALLOWED_ORIGINS
    @Value("${cors.allowed-origins:http://localhost:3000,http://localhost:8081}")
    private List<String> allowedOrigins;

    private static final String[] WHITELIST = {
        "/admin/login",
        "/customer/login",
        "/customer/register",
    };

    // SePay gọi webhook server-to-server, xác thực bằng chữ ký X-SePay-Signature thay vì JWT
    private static final String SEPAY_WEBHOOK = "/payments/sepay/webhook";

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) {
        http
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(
                session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint((request, response, authException) -> {
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    objectMapper.writeValue(response.getOutputStream(),
                        Map.of("success", false, "message",
                            "Unauthorized: " + authException.getMessage()));
                })
                .accessDeniedHandler((request, response, accessDeniedException) -> {
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    objectMapper.writeValue(response.getOutputStream(),
                        Map.of("success", false, "message",
                            "Access denied: " + accessDeniedException.getMessage()));
                }))
            .authorizeHttpRequests(auth -> auth
                // Async dispatch của SSE (khi kết nối đóng) không đi qua JwtAuthenticationFilter;
                // request gốc đã được xác thực nên không kiểm tra lại
                .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/reviews/*/me").hasRole("CUSTOMER")
                // /health/** gồm cả /health/liveness, /health/readiness mà Kubernetes probe gọi
                .requestMatchers(HttpMethod.GET,
                    "/health", "/health/**",
                    "/books/catalog", "/books/recommendations", "/books/*/overview", "/books/*/chapters/list",
                    // Chương miễn phí xem được khi chưa đăng nhập; ChapterService kiểm tra quyền theo từng chương
                    "/books/*/chapters/*/attachments", "/books/*/chapters/*/content",
                    "/books/catalog", "/books/recommendations", "/books/*/recommendations", "/books/*/overview", "/books/*/chapters/list",
                    "/categories", "/categories/**",
                    "/authors", "/authors/**",
                    "/reviews/**"
                ).permitAll()
                // .requestMatchers(HttpMethod.GET,
                //     "/health", "/health/**"
                // ).permitAll()

                .requestMatchers(HttpMethod.POST, WHITELIST).permitAll()
                .requestMatchers(HttpMethod.POST, SEPAY_WEBHOOK).permitAll()
                .anyRequest().authenticated())
            .addFilterBefore(jwtAuthenticationFilter(), UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public JwtAuthenticationFilter jwtAuthenticationFilter() {
        return new JwtAuthenticationFilter(tokenProvider);
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();

        configuration.setAllowedOriginPatterns(allowedOrigins.stream()
            .map(String::trim)
            .filter(origin -> !origin.isEmpty())
            .toList());
        configuration.setAllowedMethods(
            List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }
}
