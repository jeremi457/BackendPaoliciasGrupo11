package cl.paolicias.auth.entities;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class UsuarioTest {

    @Test
    void unUsuarioNuevoQuedaActivoYConFechaDeCreacion() {
        Usuario usuario = new Usuario("ana@correo.cl", "hash", "Ana", Rol.CLIENTE);

        assertTrue(usuario.isActivo());
        assertNotNull(usuario.getCreadoEn());
        assertEquals("ana@correo.cl", usuario.getEmail());
        assertEquals("hash", usuario.getPasswordHash());
        assertEquals("Ana", usuario.getNombre());
        assertEquals(Rol.CLIENTE, usuario.getRol());
    }

    @Test
    void elEnumDeRolesTieneLosTresPerfilesDelSistema() {
        assertEquals(3, Rol.values().length);
        assertEquals(Rol.ADMIN, Rol.valueOf("ADMIN"));
        assertEquals(Rol.STAFF, Rol.valueOf("STAFF"));
        assertEquals(Rol.CLIENTE, Rol.valueOf("CLIENTE"));
    }
}