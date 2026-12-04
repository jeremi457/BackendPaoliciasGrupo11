package cl.paolicias.auth.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;

/**
 * Protege POST /auth/registro/staff: solo un ADMIN con token válido puede crear personal.
 */
class AdminInterceptorTest {

    private static final String SECRETO = "secreto-de-prueba-con-mas-de-32-caracteres-ok";

    private final JwtService jwtService = new JwtService(SECRETO, 60);
    private final AdminInterceptor interceptor = new AdminInterceptor(jwtService);
    private final MockHttpServletResponse respuesta = new MockHttpServletResponse();

    private static MockHttpServletRequest peticion(String cabeceraAuthorization) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/auth/registro/staff");
        if (cabeceraAuthorization != null) {
            request.addHeader("Authorization", cabeceraAuthorization);
        }
        return request;
    }

    private HttpStatusCode estadoDelRechazo(MockHttpServletRequest request) {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> interceptor.preHandle(request, respuesta, new Object()));
        return error.getStatusCode();
    }

    @Test
    void sinCabeceraAuthorizationDevuelveUnauthorized() {
        assertEquals(HttpStatus.UNAUTHORIZED, estadoDelRechazo(peticion(null)));
    }

    @Test
    void conUnEsquemaDistintoDeBearerDevuelveUnauthorized() {
        assertEquals(HttpStatus.UNAUTHORIZED, estadoDelRechazo(peticion("Basic dXN1YXJpbzpjbGF2ZQ==")));
    }

    @Test
    void conBearerSinTokenDevuelveUnauthorized() {
        assertEquals(HttpStatus.UNAUTHORIZED, estadoDelRechazo(peticion("Bearer ")));
    }

    @Test
    void unTokenInvalidoDevuelveUnauthorized() {
        assertEquals(HttpStatus.UNAUTHORIZED, estadoDelRechazo(peticion("Bearer esto-no-es-un-jwt")));
    }

    @Test
    void unTokenExpiradoDevuelveUnauthorized() {
        String vencido = new JwtService(SECRETO, -1).generarToken("admin@correo.cl", "ADMIN");

        assertEquals(HttpStatus.UNAUTHORIZED, estadoDelRechazo(peticion("Bearer " + vencido)));
    }

    @Test
    void unTokenFirmadoConOtroSecretoDevuelveUnauthorized() {
        String ajeno = new JwtService("otro-secreto-distinto-con-mas-de-32-caracteres", 60)
                .generarToken("admin@correo.cl", "ADMIN");

        assertEquals(HttpStatus.UNAUTHORIZED, estadoDelRechazo(peticion("Bearer " + ajeno)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CLIENTE", "STAFF"})
    void losRolesQueNoSonAdminRecibenForbidden(String rol) {
        String token = jwtService.generarToken("usuario@correo.cl", rol);

        assertEquals(HttpStatus.FORBIDDEN, estadoDelRechazo(peticion("Bearer " + token)));
    }

    @Test
    void elAdministradorPuedeCrearPersonal() {
        String token = jwtService.generarToken("admin@correo.cl", "ADMIN");

        assertTrue(interceptor.preHandle(peticion("Bearer " + token), respuesta, new Object()));
    }
}