package identity.config;

import identity.auth.AuthService;
import identity.persistence.UserRepository;
import identity.persistence.UserRole;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class BootstrapManagerRunner implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(BootstrapManagerRunner.class);

    private final AuthService authService;
    private final String username;
    private final String password;
    private final UserRepository userRepository;

    public BootstrapManagerRunner(AuthService authService,
                                  @Value("${app.bootstrap-manager.username:}") String username,
                                  @Value("${app.bootstrap-manager.password:}") String password,
                                  UserRepository userRepository) {
        this.authService = authService;
        this.username = username;
        this.password = password;
        this.userRepository = userRepository;
    }

    @Override
    public void run(ApplicationArguments args) {
        boolean hasUsername = StringUtils.hasText(username);
        boolean hasPassword = StringUtils.hasText(password);
        if (!hasUsername && !hasPassword) {
            log.info("No bootstrap manager configured; provision the first MANAGER through controlled deployment setup");
            return;
        }
        if (!hasUsername || !hasPassword) {
            throw new IllegalStateException("Both AUTH_BOOTSTRAP_MANAGER_USERNAME and AUTH_BOOTSTRAP_MANAGER_PASSWORD must be set together");
        }

        try {
            var created = authService.ensureBootstrapManager(username, password);
            if (created == null) {
                log.info("A MANAGER account already exists; bootstrap skipped");
            } else {
                log.warn("Initial MANAGER account '{}' was created. Remove bootstrap credentials from deployment configuration", created.username());
            }
        } catch (DataIntegrityViolationException ex) {

            if (userRepository.existsByRole(UserRole.MANAGER)) {
                log.info("A MANAGER was provisioned concurrently by another instance; bootstrap completed");
                return;
            }
            throw ex;
        }
    }
}
