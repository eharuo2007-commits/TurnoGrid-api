package com.turnogrid.escalas.config;

import com.turnogrid.escalas.domain.User;
import com.turnogrid.escalas.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Codifica as senhas dos usuários de seed em ambientes não-prod.
 * A senha pode ser configurada via variável de ambiente APP_SEED_PASSWORD.
 */
@Component
@Profile("!prod")
public class SeedPasswordInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SeedPasswordInitializer.class);
    private static final String PLACEHOLDER = "{SEED_PENDING}";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final String seedPassword;

    public SeedPasswordInitializer(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            @Value("${APP_SEED_PASSWORD:Demo@1234}") String seedPassword) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.seedPassword = seedPassword;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        List<User> pending = userRepository.findByPasswordHash(PLACEHOLDER);
        if (!pending.isEmpty()) {
            String encoded = passwordEncoder.encode(seedPassword);
            for (User u : pending) {
                u.setPasswordHash(encoded);
            }
            userRepository.saveAll(pending);
            log.info("Inicializadas senhas BCrypt para {} usuários de seed (perfil dev/test).", pending.size());
        }
    }
}
