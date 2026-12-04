package cl.paolicias.pagos.security;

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

    @Test
    void subirUnComprobanteNoPideToken() {
        assertTrue(interceptor.preHandle(peticion("POST", "/pagos/5/comprobante", null), respuesta, new Object()));
    }

    @Test
    void laRutaDeSaludEsPublica() {
        assertTrue(interceptor.preHandle(peticion("GET", "/pagos/salud", null), respuesta, new Object()));
    }

    @Test
    void verUnComprobanteSinTokenDevuelveUnauthorized() {
        // Subir es público, pero ver la imagen es solo del administrador
        assertEquals(HttpStatus.UNAUTHORIZED, estadoDelRechazo(peticion("GET", "/pagos/5/comprobante", null)));
    }

    @Test
    void validarUnPagoSinTokenDevuelveUnauthorized() {
        assertEquals(HttpStatus.UNAUTHORIZED, estadoDelRechazo(peticion("PATCH", "/pagos/5/validacion", null)));
    }

    @Test
    void unTokenInvalidoDevuelveUnauthorized() {
        assertEquals(HttpStatus.UNAUTHORIZED,
                estadoDelRechazo(peticion("PATCH", "/pagos/5/validacion", "esto-no-es-un-jwt")));
    }

    @Test
    void unTokenExpiradoDevuelveUnauthorized() {
        assertEquals(HttpStatus.UNAUTHORIZED,
                estadoDelRechazo(peticion("PATCH", "/pagos/5/validacion", token("ADMIN", -60_000))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CLIENTE", "STAFF"})
    void losRolesQueNoSonAdminRecibenForbidden(String rol) {
        assertEquals(HttpStatus.FORBIDDEN,
                estadoDelRechazo(peticion("PATCH", "/pagos/5/validacion", token(rol, 60_000))));
    }

    @Test
    void elAdministradorPuedeValidarPagos() {
        MockHttpServletRequest request = peticion("PATCH", "/pagos/5/validacion", token("ADMIN", 60_000));

        assertTrue(interceptor.preHandle(request, respuesta, new Object()));
    }

    @Test
    void elAdministradorPuedeVerComprobantes() {
        MockHttpServletRequest request = peticion("GET", "/pagos/5/comprobante", token("ADMIN", 60_000));

        assertTrue(interceptor.preHandle(request, respuesta, new Object()));
    }
}