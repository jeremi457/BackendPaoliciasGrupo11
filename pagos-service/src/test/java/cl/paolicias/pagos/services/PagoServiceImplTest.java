package cl.paolicias.pagos.services;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cl.paolicias.pagos.client.ReservaInfo;
import cl.paolicias.pagos.client.ReservasClient;
import cl.paolicias.pagos.dto.PagoResponse;
import cl.paolicias.pagos.entities.Comprobante;
import cl.paolicias.pagos.entities.EstadoPago;
import cl.paolicias.pagos.entities.Pago;
import cl.paolicias.pagos.repository.ComprobanteRepository;
import cl.paolicias.pagos.repository.PagoRepository;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class PagoServiceImplTest {

    private static final long RESERVA_ID = 5L;
    private static final long MAX_BYTES = 5L * 1024 * 1024;

    @Mock
    private PagoRepository pagoRepository;

    @Mock
    private ComprobanteRepository comprobanteRepository;

    @Mock
    private ReservasClient reservasClient;

    @InjectMocks
    private PagoServiceImpl service;

    // ---------- Utilidades ----------

    private static ReservaInfo reserva(String estado) {
        return new ReservaInfo(RESERVA_ID, "ana@correo.cl", 1L, "Torta", "2030-12-20", "Tarde",
                30, "912345678", "", 60000, 30000, estado, "2030-12-01T10:00:00");
    }

    private static MultipartFile jpg(byte[] bytes) {
        return new MockMultipartFile("archivo", "comprobante.jpg", "image/jpeg", bytes);
    }

    private static void assertEstado(HttpStatus esperado, Executable accion) {
        ResponseStatusException error = assertThrows(ResponseStatusException.class, accion);
        assertEquals(esperado, error.getStatusCode());
    }

    private static Pago pago(EstadoPago estado) {
        Pago pago = new Pago();
        pago.setReservaId(RESERVA_ID);
        pago.setMonto(30000);
        pago.setEstado(estado);
        pago.setEnviadoEn(LocalDateTime.now().minusDays(1));
        return pago;
    }

    // ---------- Subir comprobante: validaciones del archivo ----------

    @Test
    void subirSinArchivoDevuelveBadRequest() {
        assertEstado(HttpStatus.BAD_REQUEST, () -> service.subirComprobante(RESERVA_ID, null));
        verifyNoInteractions(reservasClient);
    }

    @Test
    void subirArchivoVacioDevuelveBadRequest() {
        MultipartFile vacio = new MockMultipartFile("archivo", new byte[0]);

        assertEstado(HttpStatus.BAD_REQUEST, () -> service.subirComprobante(RESERVA_ID, vacio));
        verifyNoInteractions(reservasClient);
    }

    @Test
    void subirImagenDeMasDe5MbDevuelveBadRequest() {
        MultipartFile grande = mock(MultipartFile.class);
        when(grande.isEmpty()).thenReturn(false);
        when(grande.getSize()).thenReturn(MAX_BYTES + 1);

        assertEstado(HttpStatus.BAD_REQUEST, () -> service.subirComprobante(RESERVA_ID, grande));
        verifyNoInteractions(reservasClient);
    }

    @Test
    void subirUnPdfDevuelveBadRequest() {
        MultipartFile pdf = new MockMultipartFile("archivo", "doc.pdf", "application/pdf", new byte[] {1, 2});

        assertEstado(HttpStatus.BAD_REQUEST, () -> service.subirComprobante(RESERVA_ID, pdf));
        verifyNoInteractions(reservasClient);
    }

    @Test
    void subirSinTipoDeContenidoDevuelveBadRequest() {
        MultipartFile sinTipo = new MockMultipartFile("archivo", "doc", null, new byte[] {1, 2});

        assertEstado(HttpStatus.BAD_REQUEST, () -> service.subirComprobante(RESERVA_ID, sinTipo));
        verifyNoInteractions(reservasClient);
    }

    // ---------- Subir comprobante: reglas de negocio ----------

    @Test
    void subirParaUnaReservaYaConfirmadaDevuelveBadRequest() {
        when(reservasClient.obtenerReserva(RESERVA_ID)).thenReturn(reserva("CONFIRMADA"));

        assertEstado(HttpStatus.BAD_REQUEST, () -> service.subirComprobante(RESERVA_ID, jpg(new byte[] {1})));
        verify(comprobanteRepository, never()).save(any(Comprobante.class));
        verify(pagoRepository, never()).save(any(Pago.class));
        verify(reservasClient, never()).cambiarEstado(anyLong(), anyString());
    }

    @Test
    void subirParaUnaReservaInexistenteSePropagaElNotFound() {
        when(reservasClient.obtenerReserva(RESERVA_ID)).thenThrow(
                new ResponseStatusException(HttpStatus.NOT_FOUND, "La reserva no existe."));

        assertEstado(HttpStatus.NOT_FOUND, () -> service.subirComprobante(RESERVA_ID, jpg(new byte[] {1})));
        verify(pagoRepository, never()).save(any(Pago.class));
    }

    @Test
    void subirGuardaElComprobanteCreaElPagoYMarcaLaReservaComoEnviada() {
        byte[] bytes = {10, 20, 30};
        when(reservasClient.obtenerReserva(RESERVA_ID)).thenReturn(reserva("PENDIENTE_PAGO"));
        when(comprobanteRepository.findByReservaId(RESERVA_ID)).thenReturn(Optional.empty());
        when(pagoRepository.findByReservaId(RESERVA_ID)).thenReturn(Optional.empty());

        PagoResponse respuesta = service.subirComprobante(RESERVA_ID, jpg(bytes));

        ArgumentCaptor<Comprobante> comprobante = ArgumentCaptor.forClass(Comprobante.class);
        verify(comprobanteRepository).save(comprobante.capture());
        assertEquals(RESERVA_ID, comprobante.getValue().getReservaId());
        assertEquals("image/jpeg", comprobante.getValue().getContentType());
        assertArrayEquals(bytes, comprobante.getValue().getDatos());

        ArgumentCaptor<Pago> pago = ArgumentCaptor.forClass(Pago.class);
        verify(pagoRepository).save(pago.capture());
        assertEquals(30000, pago.getValue().getMonto());       // el monto es el abono de la reserva
        assertEquals(EstadoPago.ENVIADO, pago.getValue().getEstado());
        assertNotNull(pago.getValue().getEnviadoEn());
        assertNull(pago.getValue().getValidadoEn());

        verify(reservasClient).cambiarEstado(RESERVA_ID, "COMPROBANTE_ENVIADO");
        assertEquals(RESERVA_ID, respuesta.reservaId());
        assertEquals(30000, respuesta.monto());
        assertEquals("ENVIADO", respuesta.estado());
    }

    @Test
    void subirTrasUnRechazoReemplazaElComprobanteYReiniciaElPago() {
        byte[] nuevos = {7, 8, 9};
        Comprobante anterior = new Comprobante();
        anterior.setReservaId(RESERVA_ID);
        anterior.setContentType("image/png");
        anterior.setDatos(new byte[] {1});
        Pago rechazado = pago(EstadoPago.RECHAZADO);
        rechazado.setValidadoEn(LocalDateTime.now().minusHours(1));
        when(reservasClient.obtenerReserva(RESERVA_ID)).thenReturn(reserva("RECHAZADA"));
        when(comprobanteRepository.findByReservaId(RESERVA_ID)).thenReturn(Optional.of(anterior));
        when(pagoRepository.findByReservaId(RESERVA_ID)).thenReturn(Optional.of(rechazado));

        PagoResponse respuesta = service.subirComprobante(RESERVA_ID, jpg(nuevos));

        verify(comprobanteRepository).save(anterior);
        assertEquals("image/jpeg", anterior.getContentType());
        assertArrayEquals(nuevos, anterior.getDatos());
        verify(pagoRepository).save(rechazado);
        assertEquals(EstadoPago.ENVIADO, rechazado.getEstado());
        assertNull(rechazado.getValidadoEn());
        assertEquals("ENVIADO", respuesta.estado());
    }

    @Test
    void siReservasNoPuedeCambiarElEstadoSePropagaElError() {
        when(reservasClient.obtenerReserva(RESERVA_ID)).thenReturn(reserva("PENDIENTE_PAGO"));
        when(comprobanteRepository.findByReservaId(RESERVA_ID)).thenReturn(Optional.empty());
        when(pagoRepository.findByReservaId(RESERVA_ID)).thenReturn(Optional.empty());
        doThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "No disponible"))
                .when(reservasClient).cambiarEstado(RESERVA_ID, "COMPROBANTE_ENVIADO");

        assertEstado(HttpStatus.SERVICE_UNAVAILABLE,
                () -> service.subirComprobante(RESERVA_ID, jpg(new byte[] {1})));
    }

    @Test
    void subirConErrorDeLecturaDevuelveErrorInterno() throws IOException {
        MultipartFile defectuoso = mock(MultipartFile.class);
        when(defectuoso.isEmpty()).thenReturn(false);
        when(defectuoso.getSize()).thenReturn(10L);
        when(defectuoso.getContentType()).thenReturn("image/png");
        when(defectuoso.getBytes()).thenThrow(new IOException("fallo de lectura"));
        when(reservasClient.obtenerReserva(RESERVA_ID)).thenReturn(reserva("PENDIENTE_PAGO"));

        assertEstado(HttpStatus.INTERNAL_SERVER_ERROR, () -> service.subirComprobante(RESERVA_ID, defectuoso));
        verify(comprobanteRepository, never()).save(any(Comprobante.class));
    }

    // ---------- Ver comprobante ----------

    @Test
    void obtenerComprobanteDevuelveLaImagenGuardada() {
        Comprobante comprobante = new Comprobante();
        comprobante.setReservaId(RESERVA_ID);
        when(comprobanteRepository.findByReservaId(RESERVA_ID)).thenReturn(Optional.of(comprobante));

        assertSame(comprobante, service.obtenerComprobante(RESERVA_ID));
    }

    @Test
    void obtenerComprobanteInexistenteDevuelveNotFound() {
        when(comprobanteRepository.findByReservaId(RESERVA_ID)).thenReturn(Optional.empty());

        assertEstado(HttpStatus.NOT_FOUND, () -> service.obtenerComprobante(RESERVA_ID));
    }

    // ---------- Validar el pago ----------

    @Test
    void validarSinDecisionDevuelveBadRequest() {
        assertEstado(HttpStatus.BAD_REQUEST, () -> service.validar(RESERVA_ID, null));
        verifyNoInteractions(pagoRepository);
        verifyNoInteractions(reservasClient);
    }

    @Test
    void validarUnPagoInexistenteDevuelveNotFound() {
        when(pagoRepository.findByReservaId(RESERVA_ID)).thenReturn(Optional.empty());

        assertEstado(HttpStatus.NOT_FOUND, () -> service.validar(RESERVA_ID, true));
        verifyNoInteractions(reservasClient);
    }

    @Test
    void validarUnPagoYaRevisadoDevuelveBadRequest() {
        when(pagoRepository.findByReservaId(RESERVA_ID)).thenReturn(Optional.of(pago(EstadoPago.APROBADO)));

        assertEstado(HttpStatus.BAD_REQUEST, () -> service.validar(RESERVA_ID, false));
        verify(pagoRepository, never()).save(any(Pago.class));
        verifyNoInteractions(reservasClient);
    }

    @Test
    void aprobarElPagoConfirmaLaReserva() {
        Pago enviado = pago(EstadoPago.ENVIADO);
        when(pagoRepository.findByReservaId(RESERVA_ID)).thenReturn(Optional.of(enviado));

        PagoResponse respuesta = service.validar(RESERVA_ID, true);

        assertEquals(EstadoPago.APROBADO, enviado.getEstado());
        assertNotNull(enviado.getValidadoEn());
        verify(pagoRepository).save(enviado);
        verify(reservasClient).cambiarEstado(RESERVA_ID, "CONFIRMADA");
        assertEquals("APROBADO", respuesta.estado());
        assertEquals(30000, respuesta.monto());
    }

    @Test
    void rechazarElPagoMarcaLaReservaComoRechazada() {
        Pago enviado = pago(EstadoPago.ENVIADO);
        when(pagoRepository.findByReservaId(RESERVA_ID)).thenReturn(Optional.of(enviado));

        PagoResponse respuesta = service.validar(RESERVA_ID, false);

        assertEquals(EstadoPago.RECHAZADO, enviado.getEstado());
        assertNotNull(enviado.getValidadoEn());
        verify(reservasClient).cambiarEstado(RESERVA_ID, "RECHAZADA");
        assertEquals("RECHAZADO", respuesta.estado());
    }
}