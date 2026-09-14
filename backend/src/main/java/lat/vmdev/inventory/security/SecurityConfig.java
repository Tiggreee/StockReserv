package lat.vmdev.inventory.security;

import java.util.Collection;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {

    @Bean
    @ConditionalOnProperty(
            prefix = "inventory.security",
            name = "enabled",
            havingValue = "false",
            matchIfMissing = true)
    SecurityFilterChain openFilterChain(HttpSecurity http) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        return http.build();
    }

    @Bean
    @ConditionalOnProperty(prefix = "inventory.security", name = "enabled", havingValue = "true")
    SecurityFilterChain securedFilterChain(
            HttpSecurity http,
            Converter<Jwt, Collection<GrantedAuthority>> roleConverter)
            throws Exception {
        var jwtConverter = new JwtAuthenticationConverter();
        jwtConverter.setJwtGrantedAuthoritiesConverter(roleConverter);

        http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/info", "/actuator/prometheus")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/stock/*")
                        .permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/stock", "/api/v1/stock/**")
                        .hasRole("OPS_ADMIN")
                        .requestMatchers("/api/v1/dead-letters", "/api/v1/dead-letters/**")
                        .hasRole("OPS_ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/reservations/*/confirm")
                        .hasAnyRole("OPS_ADMIN", "ORDER_MANAGER")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/reservations/*")
                        .hasAnyRole("OPS_ADMIN", "ORDER_MANAGER")
                        .anyRequest()
                        .permitAll())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtConverter)));

        return http.build();
    }

    @Bean
    Converter<Jwt, Collection<GrantedAuthority>> jwtRoleConverter(InventorySecurityProperties props) {
        return new JwtRoleConverter(props);
    }
}
