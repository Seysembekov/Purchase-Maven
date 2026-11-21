package purchase.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
@Profile("dev")
public class DevUserConfig {

    @Bean
    public UserDetailsService devUsers(PasswordEncoder passwordEncoder) {
        return new InMemoryUserDetailsManager(
                User.withUsername("requester-dev")
                        .password(passwordEncoder.encode("requester123"))
                        .roles("REQUESTER")
                        .build(),
                User.withUsername("manager-dev")
                        .password(passwordEncoder.encode("manager123"))
                        .roles("MANAGER")
                        .build()
        );
    }
}
