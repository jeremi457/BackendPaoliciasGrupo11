package cl.paolicias.auth.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cl.paolicias.auth.entities.Rol;
import cl.paolicias.auth.entities.Usuario;
import cl.paolicias.auth.repository.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class DataInitializerTest {

    @Mock
    private UsuarioRepository repository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private DataInitializer inicializador;

    @BeforeEach
    void configurarAdministrador() {
        // En producción estos valores llegan con @Value desde ADMIN_EMAIL, ADMIN_PASSWORD y ADMIN_NOMBRE
        ReflectionTestUtils.setField(inicializador, "email", "  Admin@Correo.CL ");
        ReflectionTestUtils.setField(inicializador, "password", "Admin12345");
        ReflectionTestUtils.setField(inicializador, "nombre", "Dueña");
    }

    @Test
    void creaElAdministradorSiNoExiste() {
        when(repository.existsByEmail("admin@correo.cl")).thenReturn(false);
        when(passwordEncoder.encode("Admin12345")).thenReturn("hash-bcrypt");

        inicializador.run();

        ArgumentCaptor<Usuario> captor = ArgumentCaptor.forClass(Usuario.class);
        verify(repository).save(captor.capture());
        Usuario admin = captor.getValue();
        assertEquals(Rol.ADMIN, admin.getRol());
        assertEquals("admin@correo.cl", admin.getEmail());
        assertEquals("hash-bcrypt", admin.getPasswordHash());
        assertEquals("Dueña", admin.getNombre());
        assertTrue(admin.isActivo());
    }

    @Test
    void noDuplicaAlAdministradorSiYaExiste() {
        when(repository.existsByEmail("admin@correo.cl")).thenReturn(true);

        inicializador.run();

        verify(repository, never()).save(any(Usuario.class));
        verifyNoInteractions(passwordEncoder);
    }
}