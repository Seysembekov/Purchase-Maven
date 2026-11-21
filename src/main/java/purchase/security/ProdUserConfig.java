package purchase.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

@Configuration
@Profile("prod")
public class ProdUserConfig {
    @Bean
    public UserDetailsService prodUsersNotConfigured() {
        return username -> {
            throw new UsernameNotFoundException("No production identity provider is configured for this lab");
        };
    }
}
