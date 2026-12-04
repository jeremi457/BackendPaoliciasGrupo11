package cl.paolicias.auth.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cl.paolicias.auth.dto.LoginRequest;
import cl.paolicias.auth.dto.LoginResponse;
import cl.paolicias.auth.dto.RegistroRequest;
import cl.paolicias.auth.dto.UsuarioResponse;
import cl.paolicias.auth.entities.Rol;
import cl.paolicias.auth.entities.Usuario;
import cl.paolicias.auth.repository.UsuarioRepository;
import cl.paolicias.auth.security.JwtService;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplTest {

    private static final String MENSAJE_CREDENCIALES = "Correo o contraseña incorrectos.";

    @Mock
    private UsuarioRepository repository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    @InjectMocks
    private AuthServiceImpl service;

    // ---------- Utilidades ----------

    private static RegistroRequest registro(String nombre, String email, String password) {
        return new RegistroRequest(nombre, email, password);
    }

    private static RegistroRequest registroValido() {
        return registro("Ana Pérez", "ana@correo.cl", "clave12345");
    }

    private static ResponseStatusException assertEstado(HttpStatus esperado, Executable accion) {
        ResponseStatusException error = assertThrows(ResponseStatusException.class, accion);
        assertEquals(esperado, error.getStatusCode());
        return error;
    }

    private void verificarQueNoSeTocoNada() {
        verifyNoInteractions(repository);
        verifyNoInteractions(passwordEncoder);
        verifyNoInteractions(jwtService);
    }

    private void prepararGuardadoExitoso(String correo, String claveEnTextoPlano) {
        when(repository.existsByEmail(correo)).thenReturn(false);
        when(passwordEncoder.encode(claveEnTextoPlano)).thenReturn("hash-bcrypt");
        when(repository.save(any(Usuario.class))).thenAnswer(inv -> {
            Usuario usuario = inv.getArgument(0);
            usuario.setId(10L);
            return usuario;
        });
    }

    // ---------- Registro de clientes ----------

    @Test
    void registrarCreaUnClienteConLaContrasenaCifrada() {
        prepararGuardadoExitoso("ana@correo.cl", "clave12345");
        when(jwtService.generarToken("ana@correo.cl", "CLIENTE")).thenReturn("token-falso");

        LoginResponse respuesta = service.registrar(registroValido());

        ArgumentCaptor<Usuario> captor = ArgumentCaptor.forClass(Usuario.class);
        verify(repository).save(captor.capture());
        Usuario guardado = captor.getValue();
        assertEquals(Rol.CLIENTE, guardado.getRol());
        assertEquals("hash-bcrypt", guardado.getPasswordHash());
        assertNotEquals("clave12345", guardado.getPasswordHash());
        assertTrue(guardado.isActivo());
        assertEquals("CLIENTE", respuesta.rol());
        assertEquals("Ana Pérez", respuesta.nombre());
        assertEquals("token-falso", respuesta.token());
    }

    @Test
    void registrarNormalizaElCorreoYRecortaElNombre() {
        prepararGuardadoExitoso("ana@correo.cl", "clave12345");
        when(jwtService.generarToken("ana@correo.cl", "CLIENTE")).thenReturn("token-falso");

        service.registrar(registro("  Ana Pérez  ", "  ANA@Correo.CL ", "clave12345"));

        ArgumentCaptor<Usuario> captor = ArgumentCaptor.forClass(Usuario.class);
        verify(repository).save(captor.capture());
        assertEquals("ana@correo.cl", captor.getValue().getEmail());
        assertEquals("Ana Pérez", captor.getValue().getNombre());
    }

    @Test
    void registrarSiempreCreaRolClienteAunqueElCorreoParezcaDeAdministrador() {
        prepararGuardadoExitoso("admin@correo.cl", "clave12345");
        when(jwtService.generarToken("admin@correo.cl", "CLIENTE")).thenReturn("token-falso");

        LoginResponse respuesta = service.registrar(registro("Falso Admin", "admin@correo.cl", "clave12345"));

        assertEquals("CLIENTE", respuesta.rol());
    }

    @Test
    void registrarAceptaLosLimitesDeNombreYContrasena() {
        when(repository.existsByEmail("ana@correo.cl")).thenReturn(false);
        when(passwordEncoder.encode("a".repeat(72))).thenReturn("hash-bcrypt");
        when(repository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));
        when(jwtService.generarToken("ana@correo.cl", "CLIENTE")).thenReturn("token-falso");

        LoginResponse respuesta = service.registrar(registro("n".repeat(60), "ana@correo.cl", "a".repeat(72)));

        assertEquals(60, respuesta.nombre().length());
    }

    @Test
    void registrarAceptaUnaContrasenaDeExactamente8Caracteres() {
        prepararGuardadoExitoso("ana@correo.cl", "12345678");
        when(jwtService.generarToken("ana@correo.cl", "CLIENTE")).thenReturn("token-falso");

        LoginResponse respuesta = service.registrar(registro("Ana", "ana@correo.cl", "12345678"));

        assertEquals("token-falso", respuesta.token());
    }

    @Test
    void registrarConCorreoRepetidoDevuelveConflict() {
        when(repository.existsByEmail("ana@correo.cl")).thenReturn(true);

        ResponseStatusException error = assertEstado(HttpStatus.CONFLICT, () -> service.registrar(registroValido()));

        assertEquals("El correo ya está registrado.", error.getReason());
        verify(repository, never()).save(any(Usuario.class));
        verifyNoInteractions(jwtService);
    }

    @Test
    void registrarConCorreoRepetidoEnRegistroSimultaneoDevuelveConflict() {
        when(repository.existsByEmail("ana@correo.cl")).thenReturn(false);
        when(passwordEncoder.encode("clave12345")).thenReturn("hash-bcrypt");
        when(repository.save(any(Usuario.class))).thenThrow(new DataIntegrityViolationException("correo duplicado"));

        assertEstado(HttpStatus.CONFLICT, () -> service.registrar(registroValido()));
        verifyNoInteractions(jwtService);
    }

    // ---------- Validaciones del registro ----------

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void registrarSinNombreDevuelveBadRequest(String nombre) {
        assertEstado(HttpStatus.BAD_REQUEST,
                () -> service.registrar(registro(nombre, "ana@correo.cl", "clave12345")));
        verificarQueNoSeTocoNada();
    }

    @Test
    void registrarConNombreDeMasDe60CaracteresDevuelveBadRequest() {
        assertEstado(HttpStatus.BAD_REQUEST,
                () -> service.registrar(registro("n".repeat(61), "ana@correo.cl", "clave12345")));
        verificarQueNoSeTocoNada();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"sin-arroba", "a@b", "a b@correo.cl", "@correo.cl", "ana@"})
    void registrarConCorreoInvalidoDevuelveBadRequest(String correo) {
        assertEstado(HttpStatus.BAD_REQUEST,
                () -> service.registrar(registro("Ana", correo, "clave12345")));
        verificarQueNoSeTocoNada();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"1234567", "corta"})
    void registrarConContrasenaDeMenosDe8CaracteresDevuelveBadRequest(String clave) {
        assertEstado(HttpStatus.BAD_REQUEST,
                () -> service.registrar(registro("Ana", "ana@correo.cl", clave)));
        verificarQueNoSeTocoNada();
    }

    @Test
    void registrarConContrasenaDeMasDe72CaracteresDevuelveBadRequest() {
        assertEstado(HttpStatus.BAD_REQUEST,
                () -> service.registrar(registro("Ana", "ana@correo.cl", "a".repeat(73))));
        verificarQueNoSeTocoNada();
    }

    // ---------- Registro de personal ----------

    @Test
    void registrarStaffCreaUnUsuarioConRolStaffYNoEmiteToken() {
        prepararGuardadoExitoso("luis@correo.cl", "staff12345");

        UsuarioResponse respuesta = service.registrarStaff(registro("Luis Soto", "luis@correo.cl", "staff12345"));

        ArgumentCaptor<Usuario> captor = ArgumentCaptor.forClass(Usuario.class);
        verify(repository).save(captor.capture());
        assertEquals(Rol.STAFF, captor.getValue().getRol());
        assertEquals("hash-bcrypt", captor.getValue().getPasswordHash());
        assertEquals(10L, respuesta.id());
        assertEquals("Luis Soto", respuesta.nombre());
        assertEquals("luis@correo.cl", respuesta.email());
        assertEquals("STAFF", respuesta.rol());
        verifyNoInteractions(jwtService);
    }

    @Test
    void registrarStaffConCorreoRepetidoDevuelveConflict() {
        when(repository.existsByEmail("luis@correo.cl")).thenReturn(true);

        assertEstado(HttpStatus.CONFLICT,
                () -> service.registrarStaff(registro("Luis", "luis@correo.cl", "staff12345")));
        verify(repository, never()).save(any(Usuario.class));
    }

    @Test
    void registrarStaffConDatosInvalidosDevuelveBadRequest() {
        assertEstado(HttpStatus.BAD_REQUEST,
                () -> service.registrarStaff(registro("Luis", "correo-malo", "staff12345")));
        verificarQueNoSeTocoNada();
    }

    // ---------- Login ----------

    @Test
    void loginExitosoDevuelveElRolYElNombreDelUsuario() {
        Usuario admin = new Usuario("admin@correo.cl", "hash", "Dueña", Rol.ADMIN);
        when(repository.findByEmail("admin@correo.cl")).thenReturn(Optional.of(admin));
        when(passwordEncoder.matches("clave12345", "hash")).thenReturn(true);
        when(jwtService.generarToken("admin@correo.cl", "ADMIN")).thenReturn("token-admin");

        LoginResponse respuesta = service.login(new LoginRequest("admin@correo.cl", "clave12345"));

        assertEquals("ADMIN", respuesta.rol());
        assertEquals("Dueña", respuesta.nombre());
        assertEquals("token-admin", respuesta.token());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CLIENTE", "STAFF", "ADMIN"})
    void loginDevuelveElTokenConElRolDeCadaTipoDeUsuario(String rol) {
        Usuario usuario = new Usuario("usuario@correo.cl", "hash", "Usuario", Rol.valueOf(rol));
        when(repository.findByEmail("usuario@correo.cl")).thenReturn(Optional.of(usuario));
        when(passwordEncoder.matches("clave12345", "hash")).thenReturn(true);
        when(jwtService.generarToken("usuario@correo.cl", rol)).thenReturn("token-" + rol);

        LoginResponse respuesta = service.login(new LoginRequest("usuario@correo.cl", "clave12345"));

        assertEquals(rol, respuesta.rol());
        assertEquals("token-" + rol, respuesta.token());
    }

    @Test
    void loginNormalizaElCorreoAntesDeBuscar() {
        Usuario cliente = new Usuario("ana@correo.cl", "hash", "Ana", Rol.CLIENTE);
        when(repository.findByEmail("ana@correo.cl")).thenReturn(Optional.of(cliente));
        when(passwordEncoder.matches("clave12345", "hash")).thenReturn(true);
        when(jwtService.generarToken("ana@correo.cl", "CLIENTE")).thenReturn("token-falso");

        LoginResponse respuesta = service.login(new LoginRequest("  ANA@Correo.CL ", "clave12345"));

        assertEquals("token-falso", respuesta.token());
    }

    @Test
    void loginConContrasenaIncorrectaDevuelveUnauthorized() {
        Usuario cliente = new Usuario("ana@correo.cl", "hash", "Ana", Rol.CLIENTE);
        when(repository.findByEmail("ana@correo.cl")).thenReturn(Optional.of(cliente));
        when(passwordEncoder.matches("mala-clave", "hash")).thenReturn(false);

        ResponseStatusException error = assertEstado(HttpStatus.UNAUTHORIZED,
                () -> service.login(new LoginRequest("ana@correo.cl", "mala-clave")));

        assertEquals(MENSAJE_CREDENCIALES, error.getReason());
        verifyNoInteractions(jwtService);
    }

    @Test
    void loginConUnCorreoInexistenteUsaElMismoMensajeQueUnaContrasenaIncorrecta() {
        when(repository.findByEmail("nadie@correo.cl")).thenReturn(Optional.empty());

        ResponseStatusException error = assertEstado(HttpStatus.UNAUTHORIZED,
                () -> service.login(new LoginRequest("nadie@correo.cl", "clave12345")));

        // Mismo mensaje en ambos casos: no se revela si el correo existe
        assertEquals(MENSAJE_CREDENCIALES, error.getReason());
        verifyNoInteractions(jwtService);
    }

    @Test
    void loginDeUnUsuarioInactivoDevuelveUnauthorizedSinVerificarLaContrasena() {
        Usuario inactivo = new Usuario("luis@correo.cl", "hash", "Luis", Rol.STAFF);
        inactivo.setActivo(false);
        when(repository.findByEmail("luis@correo.cl")).thenReturn(Optional.of(inactivo));

        ResponseStatusException error = assertEstado(HttpStatus.UNAUTHORIZED,
                () -> service.login(new LoginRequest("luis@correo.cl", "staff12345")));

        assertEquals(MENSAJE_CREDENCIALES, error.getReason());
        verifyNoInteractions(passwordEncoder);
        verifyNoInteractions(jwtService);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void loginSinCorreoDevuelveBadRequest(String correo) {
        assertEstado(HttpStatus.BAD_REQUEST, () -> service.login(new LoginRequest(correo, "clave12345")));
        verificarQueNoSeTocoNada();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void loginSinContrasenaDevuelveBadRequest(String clave) {
        assertEstado(HttpStatus.BAD_REQUEST, () -> service.login(new LoginRequest("ana@correo.cl", clave)));
        verificarQueNoSeTocoNada();
    }
}