package cl.paolicias.auth.services;

import cl.paolicias.auth.dto.LoginRequest;
import cl.paolicias.auth.dto.LoginResponse;
import cl.paolicias.auth.dto.RegistroRequest;
import cl.paolicias.auth.dto.UsuarioResponse;
import cl.paolicias.auth.entities.Rol;
import cl.paolicias.auth.entities.Usuario;
import cl.paolicias.auth.repository.UsuarioRepository;
import cl.paolicias.auth.security.JwtService;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final String CREDENCIALES_INVALIDAS = "Correo o contraseña incorrectos.";

    private final UsuarioRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    @Override
    public LoginResponse login(LoginRequest request) {
        if (request.email() == null || request.email().isBlank()
                || request.password() == null || request.password().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ingresa correo y contraseña.");
        }

        Usuario usuario = repository.findByEmail(normalizar(request.email()))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, CREDENCIALES_INVALIDAS));

        if (!usuario.isActivo()
                || !passwordEncoder.matches(request.password(), usuario.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, CREDENCIALES_INVALIDAS);
        }

        return respuestaConToken(usuario);
    }

    @Override
    public LoginResponse registrar(RegistroRequest request) {
        Usuario usuario = crearUsuario(request, Rol.CLIENTE);
        return respuestaConToken(usuario);
    }

    @Override
    public UsuarioResponse registrarStaff(RegistroRequest request) {
        Usuario usuario = crearUsuario(request, Rol.STAFF);
        return new UsuarioResponse(
                usuario.getId(), usuario.getNombre(), usuario.getEmail(), usuario.getRol().name());
    }

    private Usuario crearUsuario(RegistroRequest request, Rol rol) {
        validar(request);
        String email = normalizar(request.email());

        if (repository.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El correo ya está registrado.");
        }

        Usuario usuario = new Usuario(
                email,
                passwordEncoder.encode(request.password()),
                request.nombre().trim(),
                rol);
        try {
            return repository.save(usuario);
        } catch (DataIntegrityViolationException e) {
            // Dos registros simultáneos con el mismo correo
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El correo ya está registrado.");
        }
    }

    private void validar(RegistroRequest request) {
        if (request.nombre() == null || request.nombre().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ingresa tu nombre.");
        }
        if (request.nombre().trim().length() > 60) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "El nombre no puede superar los 60 caracteres.");
        }
        if (request.email() == null || !EMAIL.matcher(request.email().trim()).matches()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Ingresa un correo electrónico válido.");
        }
        if (request.password() == null || request.password().length() < 8) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "La contraseña debe tener al menos 8 caracteres.");
        }
        if (request.password().length() > 72) {
            // BCrypt solo usa los primeros 72 bytes
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "La contraseña no puede superar los 72 caracteres.");
        }
    }

    private String normalizar(String email) {
        return email.trim().toLowerCase();
    }

    private LoginResponse respuestaConToken(Usuario usuario) {
        String rol = usuario.getRol().name();
        String token = jwtService.generarToken(usuario.getEmail(), rol);
        return new LoginResponse(token, usuario.getNombre(), rol);
    }
}