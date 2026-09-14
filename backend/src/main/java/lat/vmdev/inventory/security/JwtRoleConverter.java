package lat.vmdev.inventory.security;

import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

final class JwtRoleConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    private final JwtGrantedAuthoritiesConverter scopeConverter = new JwtGrantedAuthoritiesConverter();
    private final InventorySecurityProperties props;

    JwtRoleConverter(InventorySecurityProperties props) {
        this.props = props;
    }

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        var authorities = new LinkedHashSet<GrantedAuthority>();
        var scopeAuthorities = scopeConverter.convert(jwt);
        if (scopeAuthorities != null) {
            authorities.addAll(scopeAuthorities);
        }

        for (String role : extractRoles(jwt)) {
            if (!role.isBlank()) {
                authorities.add(new SimpleGrantedAuthority(toRole(role)));
            }
        }
        return authorities;
    }

    private List<String> extractRoles(Jwt jwt) {
        Object claim = resolveClaim(jwt.getClaims(), props.getRolesClaim());
        if (claim == null) {
            return List.of();
        }
        if (claim instanceof String) {
            String value = (String) claim;
            return Arrays.stream(value.split("[,\\s]+"))
                    .map(String::trim)
                    .filter(v -> !v.isEmpty())
                    .toList();
        }
        if (claim instanceof Collection<?>) {
            Collection<?> values = (Collection<?>) claim;
            return values.stream()
                    .map(String::valueOf)
                    .map(String::trim)
                    .filter(v -> !v.isEmpty())
                    .toList();
        }
        return List.of(String.valueOf(claim));
    }

    private static Object resolveClaim(Map<String, Object> claims, String path) {
        Object current = claims;
        for (String segment : path.split("\\.")) {
            if (!(current instanceof Map<?, ?>)) {
                return null;
            }
            Map<?, ?> map = (Map<?, ?>) current;
            current = map.get(segment);
            if (current == null) {
                return null;
            }
        }
        return current;
    }

    private static String toRole(String rawRole) {
        String normalized = rawRole.trim();
        if (normalized.regionMatches(true, 0, "ROLE_", 0, 5)) {
            normalized = normalized.substring(5);
        }
        normalized = normalized.toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        return "ROLE_" + normalized;
    }
}
