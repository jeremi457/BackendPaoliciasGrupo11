package cl.paolicias.auth.config;

import cl.paolicias.auth.entities.Rol;
import cl.paolicias.auth.entities.Usuario;
import cl.paolicias.auth.repository.UsuarioRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private final UsuarioRepository repository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.admin.email}")
    private String email;

    @Value("${app.admin.password}")
    private String password;

    @Value("${app.admin.nombre}")
    private String nombre;

    @Override
    public void run(String... args) {
        String correo = email.trim().toLowerCase();
        if (!repository.existsByEmail(correo)) {
            repository.save(new Usuario(correo, passwordEncoder.encode(password), nombre, Rol.ADMIN));
        }
    }
}