package cl.paolicias.auth.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.security.WeakKeyException;
import java.util.Date;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JwtServiceTest {

    private static final String SECRETO = "secreto-de-prueba-con-mas-de-32-caracteres-ok";
    private static final String OTRO_SECRETO = "otro-secreto-distinto-con-mas-de-32-caracteres";

    private final JwtService servicio = new JwtService(SECRETO, 60);

    @Test
    void elTokenGeneradoLlevaElCorreoYElRol() {
        String token = servicio.generarToken("ana@correo.cl", "CLIENTE");

        Claims claims = servicio.verificar(token);

        assertEquals("ana@correo.cl", claims.getSubject());
        assertEquals("CLIENTE", claims.get("rol", String.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CLIENTE", "STAFF", "ADMIN"})
    void elRolSeConservaParaCadaTipoDeUsuario(String rol) {
        Claims claims = servicio.verificar(servicio.generarToken("usuario@correo.cl", rol));

        assertEquals(rol, claims.get("rol", String.class));
    }

    @Test
    void elTokenVenceDespuesDeLosMinutosConfigurados() {
        Claims claims = servicio.verificar(servicio.generarToken("ana@correo.cl", "CLIENTE"));

        long duracion = claims.getExpiration().getTime() - claims.getIssuedAt().getTime();

        assertEquals(60 * 60_000L, duracion);
        assertTrue(claims.getExpiration().after(new Date()));
    }

    @Test
    void unTokenVencidoSeRechaza() {
        JwtService conExpiracionNegativa = new JwtService(SECRETO, -1);
        String vencido = conExpiracionNegativa.generarToken("ana@correo.cl", "CLIENTE");

        assertThrows(JwtException.class, () -> servicio.verificar(vencido));
    }

    @Test
    void unTokenFirmadoConOtroSecretoSeRechaza() {
        String ajeno = new JwtService(OTRO_SECRETO, 60).generarToken("ana@correo.cl", "ADMIN");

        assertThrows(JwtException.class, () -> servicio.verificar(ajeno));
    }

    @Test
    void unTokenAlteradoSeRechaza() {
        String token = servicio.generarToken("ana@correo.cl", "CLIENTE");
        String alterado = token.substring(0, token.length() - 2) + "xx";

        assertThrows(JwtException.class, () -> servicio.verificar(alterado));
    }

    @Test
    void unTextoQueNoEsUnJwtSeRechaza() {
        assertThrows(JwtException.class, () -> servicio.verificar("esto-no-es-un-jwt"));
    }

    @Test
    void unSecretoDemasiadoCortoNoPermiteCrearElServicio() {
        assertThrows(WeakKeyException.class, () -> new JwtService("corto", 60));
    }
}