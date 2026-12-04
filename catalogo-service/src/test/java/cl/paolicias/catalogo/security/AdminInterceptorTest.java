package cl.paolicias.catalogo.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;

class AdminInterceptorTest {

    private static final String SECRETO = "secreto-de-prueba-con-mas-de-32-caracteres-ok";

    private final AdminInterceptor interceptor = new AdminInterceptor(new JwtVerifier(SECRETO));
    private final MockHttpServletResponse respuesta = new MockHttpServletResponse();

    private static String token(String rol, long vigenciaMs) {
        return Jwts.builder()
                .subject("usuario@correo.cl")
                .claim("rol", rol)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + vigenciaMs))
                .signWith(Keys.hmacShaKeyFor(SECRETO.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }

    private static MockHttpServletRequest peticion(String metodo, String ruta, String token) {
        MockHttpServletRequest request = new MockHttpServletRequest(metodo, ruta);
        if (token != null) {
            request.addHeader("Authorization", "Bearer " + token);
        }
        return request;
    }

    private HttpStatusCode estadoDelRechazo(MockHttpServletRequest request) {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> interceptor.preHandle(request, respuesta, new Object()));
        return error.getStatusCode();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/productos", "/productos/3", "/productos/3/imagen", "/productos/salud"})
    void lasLecturasPublicasNoPidenToken(String ruta) {
        assertTrue(interceptor.preHandle(peticion("GET", ruta, null), respuesta, new Object()));
    }

    @Test
    void listarTodosSinTokenDevuelveUnauthorized() {
        assertEquals(HttpStatus.UNAUTHORIZED, estadoDelRechazo(peticion("GET", "/productos/todos", null)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "PATCH"})
    void lasEscriturasSinTokenDevuelvenUnauthorized(String metodo) {
        assertEquals(HttpStatus.UNAUTHORIZED, estadoDelRechazo(peticion(metodo, "/productos/1", null)));
    }

    @Test
    void unTokenInvalidoDevuelveUnauthorized() {
        assertEquals(HttpStatus.UNAUTHORIZED, estadoDelRechazo(peticion("POST", "/productos", "esto-no-es-un-jwt")));
    }

    @Test
    void unTokenExpiradoDevuelveUnauthorized() {
        String vencido = token("ADMIN", -60_000);

        assertEquals(HttpStatus.UNAUTHORIZED, estadoDelRechazo(peticion("POST", "/productos", vencido)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CLIENTE", "STAFF"})
    void losRolesQueNoSonAdminRecibenForbidden(String rol) {
        assertEquals(HttpStatus.FORBIDDEN,
                estadoDelRechazo(peticion("POST", "/productos", token(rol, 60_000))));
    }

    @Test
    void elAdministradorPuedeEscribir() {
        MockHttpServletRequest request = peticion("POST", "/productos", token("ADMIN", 60_000));

        assertTrue(interceptor.preHandle(request, respuesta, new Object()));
    }

    @Test
    void elAdministradorPuedeListarTodos() {
        MockHttpServletRequest request = peticion("GET", "/productos/todos", token("ADMIN", 60_000));

        assertTrue(interceptor.preHandle(request, respuesta, new Object()));
    }
}