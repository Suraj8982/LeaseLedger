package com.leaseledger.config;

import com.leaseledger.security.JwtAuthFilter;
import com.leaseledger.security.JwtService;
import jakarta.servlet.DispatcherType;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableMethodSecurity // allows @PreAuthorize("hasRole('MANAGER')") on controller methods
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtService jwtService) throws Exception {
        http
                // Use the CorsConfigurationSource bean below. This runs before authentication,
                // so the browser's preflight request (which never carries a token) is answered.
                .cors(Customizer.withDefaults())
                // CSRF attacks rely on the browser attaching a session cookie automatically.
                // We use no cookies: the token is sent in a header by our own code.
                .csrf(AbstractHttpConfigurer::disable)
                // No HTTP session. Every request must prove who it is with its token.
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // After a request is rejected (403, 404...), the servlet container
                        // forwards it internally to /error to write the response body. That
                        // forward is anonymous (the JWT filter does not run again), so if it
                        // also needed a login, every 403 would be rewritten as 401.
                        // See ForbiddenOverRealHttpTest.
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/api/auth/**").permitAll()
                        // Stripe can't log in. The webhook proves itself with its signature,
                        // checked in StripeWebhookVerifier.
                        .requestMatchers("/api/payments/stripe/webhook").permitAll()
                        .requestMatchers("/actuator/health").permitAll()
                        .anyRequest().authenticated())
                // Not logged in -> 401. (Logged in but not allowed -> 403, the default.)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .addFilterBefore(new JwtAuthFilter(jwtService), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    /**
     * Which web pages may call this API from a browser.
     *
     * <p>The React app is served from a different origin (http://localhost:5173 in
     * development, a CloudFront domain in production) than the API. Browsers block such
     * cross-origin calls unless the API says the calling origin is allowed. Before any
     * request with an Authorization header or a JSON body, the browser first sends an
     * OPTIONS "preflight" request asking permission; these settings are the answer.
     *
     * <p>CORS protects users' browsers, not the API: curl and Postman ignore it entirely.
     * Authentication is still what protects the data.
     */
    @Bean
    CorsConfigurationSource corsConfigurationSource(@Value("${leaseledger.cors.allowed-origins}") List<String> origins) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(origins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        // The browser may reuse a preflight answer for an hour instead of asking every time.
        config.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        // The web app reads this to tell visitors when a sleeping server is ready.
        source.registerCorsConfiguration("/actuator/health", config);
        return source;
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
