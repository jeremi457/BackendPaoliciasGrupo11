package cl.paolicias.reservas.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cl.paolicias.reservas.client.CatalogoClient;
import cl.paolicias.reservas.client.ProductoInfo;
import cl.paolicias.reservas.dto.ReservaRequest;
import cl.paolicias.reservas.entities.EstadoReserva;
import cl.paolicias.reservas.entities.Reserva;
import cl.paolicias.reservas.repository.ReservaRepository;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class ReservaServiceImplTest {

    private static final ZoneId ZONA = ZoneId.of("America/Santiago");
    private static final String CLAVE_INTERNA = "clave-de-prueba";

    @Mock
    private ReservaRepository repository;

    @Mock
    private CatalogoClient catalogoClient;

    @InjectMocks
    private ReservaServiceImpl service;

    @BeforeEach
    void configurarClaveInterna() {
        // El campo se inyecta con @Value en producción
        ReflectionTestUtils.setField(service, "claveInterna", CLAVE_INTERNA);
    }

    // ---------- Utilidades ----------

    private static String enDias(long dias) {
        return LocalDate.now(ZONA).plusDays(dias).toString();
    }

    private static ReservaRequest request(String fecha, String horario, Integer asistentes,
                                          String telefono, String observaciones) {
        return new ReservaRequest("ana@correo.cl", 1L, fecha, horario, asistentes, telefono, observaciones);
    }

    private static ReservaRequest valida() {
        return request(enDias(10), "Tarde", 30, "912345678", "Sin mani");
    }

    private static ProductoInfo torta(int precio, Boolean activo) {
        return new ProductoInfo(1L, "Torta", precio, "torta", activo);
    }

    private static void assertEstado(HttpStatus esperado, Executable accion) {
        ResponseStatusException error = assertThrows(ResponseStatusException.class, accion);
        assertEquals(esperado, error.getStatusCode());
    }

    private static Reserva reserva(Long id, EstadoReserva estado) {
        Reserva reserva = new Reserva();
        reserva.setId(id);
        reserva.setEstado(estado);
        return reserva;
    }

    private Reserva crearYCapturar(ReservaRequest request, ProductoInfo producto) {
        when(catalogoClient.obtenerProducto(1L)).thenReturn(producto);
        when(repository.save(any(Reserva.class))).thenAnswer(inv -> inv.getArgument(0));
        return service.crear(request);
    }

    // ---------- Crear: caso exitoso y cálculo ----------

    @Test
    void crearCalculaTotalYAbonoDelCincuentaPorCiento() {
        Reserva creada = crearYCapturar(valida(), torta(20000, true));

        assertEquals(60000, creada.getTotal());   // 20000 x (30 / 10)
        assertEquals(30000, creada.getAbono());
        assertEquals(EstadoReserva.PENDIENTE_PAGO, creada.getEstado());
        assertEquals("Torta", creada.getProductoNombre());
        assertEquals(1L, creada.getProductoId());
    }

    @Test
    void crearConElMaximoDeAsistentesMultiplicaPorDiez() {
        Reserva creada = crearYCapturar(
                request(enDias(10), "Noche", 100, "912345678", ""), torta(10000, true));

        assertEquals(100000, creada.getTotal());
        assertEquals(50000, creada.getAbono());
    }

    @Test
    void elAbonoSeRedondeaHaciaAbajoCuandoElTotalEsImpar() {
        Reserva creada = crearYCapturar(
                request(enDias(10), "Tarde", 10, "912345678", ""), torta(15001, true));

        assertEquals(15001, creada.getTotal());
        assertEquals(7500, creada.getAbono());
    }

    @Test
    void crearNormalizaElCorreoYRecortaLasObservaciones() {
        ReservaRequest request = new ReservaRequest(
                "  Ana@Correo.CL ", 1L, enDias(5), "Mañana", 20, "912345678", "  sin frutos secos  ");

        Reserva creada = crearYCapturar(request, torta(20000, true));

        assertEquals("ana@correo.cl", creada.getClienteEmail());
        assertEquals("sin frutos secos", creada.getObservaciones());
        assertEquals("Mañana", creada.getHorario());
    }

    @Test
    void crearSinObservacionesGuardaTextoVacio() {
        Reserva creada = crearYCapturar(
                request(enDias(5), "Tarde", 20, "912345678", null), torta(20000, true));

        assertEquals("", creada.getObservaciones());
    }

    @Test
    void crearAceptaLaFechaDeHoy() {
        Reserva creada = crearYCapturar(
                request(enDias(0), "Noche", 10, "912345678", ""), torta(20000, true));

        assertEquals(LocalDate.now(ZONA), creada.getFecha());
    }

    @Test
    void crearGuardaLaReservaConLaFechaIndicada() {
        crearYCapturar(valida(), torta(20000, true));

        ArgumentCaptor<Reserva> captor = ArgumentCaptor.forClass(Reserva.class);
        verify(repository).save(captor.capture());
        assertEquals(LocalDate.parse(enDias(10)), captor.getValue().getFecha());
    }

    // ---------- Crear: validaciones ----------

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"correo-sin-arroba"})
    void crearConCorreoInvalidoDevuelveBadRequest(String correo) {
        ReservaRequest request = new ReservaRequest(correo, 1L, enDias(5), "Tarde", 20, "912345678", "");

        assertEstado(HttpStatus.BAD_REQUEST, () -> service.crear(request));
        verifyNoInteractions(catalogoClient);
    }

    @Test
    void crearSinProductoDevuelveBadRequest() {
        ReservaRequest request = new ReservaRequest(
                "ana@correo.cl", null, enDias(5), "Tarde", 20, "912345678", "");

        assertEstado(HttpStatus.BAD_REQUEST, () -> service.crear(request));
        verifyNoInteractions(catalogoClient);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"20/12/2030", "no-es-fecha", "2030-13-45"})
    void crearConFechaInvalidaDevuelveBadRequest(String fecha) {
        assertEstado(HttpStatus.BAD_REQUEST,
                () -> service.crear(request(fecha, "Tarde", 20, "912345678", "")));
        verifyNoInteractions(catalogoClient);
    }

    @Test
    void crearConFechaPasadaDevuelveBadRequest() {
        assertEstado(HttpStatus.BAD_REQUEST,
                () -> service.crear(request(enDias(-1), "Tarde", 20, "912345678", "")));
        verifyNoInteractions(catalogoClient);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"Madrugada", "tarde"})
    void crearConHorarioInvalidoDevuelveBadRequest(String horario) {
        assertEstado(HttpStatus.BAD_REQUEST,
                () -> service.crear(request(enDias(5), horario, 20, "912345678", "")));
        verifyNoInteractions(catalogoClient);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 5, 15, 101, 110})
    void crearConAsistentesFueraDeReglaDevuelveBadRequest(int asistentes) {
        assertEstado(HttpStatus.BAD_REQUEST,
                () -> service.crear(request(enDias(5), "Tarde", asistentes, "912345678", "")));
        verifyNoInteractions(catalogoClient);
    }

    @Test
    void crearSinAsistentesDevuelveBadRequest() {
        assertEstado(HttpStatus.BAD_REQUEST,
                () -> service.crear(request(enDias(5), "Tarde", null, "912345678", "")));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"12345678", "9123456789", "abcdefghi", "9123 5678"})
    void crearConTelefonoInvalidoDevuelveBadRequest(String telefono) {
        assertEstado(HttpStatus.BAD_REQUEST,
                () -> service.crear(request(enDias(5), "Tarde", 20, telefono, "")));
        verifyNoInteractions(catalogoClient);
    }

    @Test
    void crearConObservacionesDeMasDe200CaracteresDevuelveBadRequest() {
        assertEstado(HttpStatus.BAD_REQUEST,
                () -> service.crear(request(enDias(5), "Tarde", 20, "912345678", "x".repeat(201))));
        verifyNoInteractions(catalogoClient);
    }

    @Test
    void crearAceptaObservacionesDeExactamente200Caracteres() {
        Reserva creada = crearYCapturar(
                request(enDias(5), "Tarde", 20, "912345678", "x".repeat(200)), torta(20000, true));

        assertEquals(200, creada.getObservaciones().length());
    }

    // ---------- Crear: catálogo ----------

    @Test
    void crearConUnProductoInactivoDevuelveBadRequest() {
        when(catalogoClient.obtenerProducto(1L)).thenReturn(torta(20000, false));

        assertEstado(HttpStatus.BAD_REQUEST, () -> service.crear(valida()));
        verify(repository, never()).save(any(Reserva.class));
    }

    @Test
    void crearConUnProductoSinEstadoActivoDevuelveBadRequest() {
        when(catalogoClient.obtenerProducto(1L)).thenReturn(torta(20000, null));

        assertEstado(HttpStatus.BAD_REQUEST, () -> service.crear(valida()));
        verify(repository, never()).save(any(Reserva.class));
    }

    @Test
    void siElCatalogoNoEstaDisponibleSePropagaElError() {
        when(catalogoClient.obtenerProducto(1L)).thenThrow(
                new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "El catálogo no está disponible."));

        assertEstado(HttpStatus.SERVICE_UNAVAILABLE, () -> service.crear(valida()));
        verify(repository, never()).save(any(Reserva.class));
    }

    // ---------- Consultas ----------

    @Test
    void listarPorEmailRecortaElCorreoAntesDeConsultar() {
        Reserva reserva = reserva(1L, EstadoReserva.PENDIENTE_PAGO);
        when(repository.findByClienteEmailIgnoreCaseOrderByIdDesc("ana@correo.cl")).thenReturn(List.of(reserva));

        List<Reserva> resultado = service.listarPorEmail("  ana@correo.cl ");

        assertEquals(1, resultado.size());
        assertSame(reserva, resultado.get(0));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void listarPorEmailSinCorreoDevuelveBadRequest(String correo) {
        assertEstado(HttpStatus.BAD_REQUEST, () -> service.listarPorEmail(correo));
        verifyNoInteractions(repository);
    }

    @Test
    void listarTodasDevuelveLoQueEntregaElRepositorio() {
        when(repository.findAllByOrderByIdDesc()).thenReturn(
                List.of(reserva(2L, EstadoReserva.CONFIRMADA), reserva(1L, EstadoReserva.PENDIENTE_PAGO)));

        assertEquals(2, service.listarTodas().size());
    }

    @Test
    void obtenerDevuelveLaReservaExistente() {
        Reserva reserva = reserva(7L, EstadoReserva.PENDIENTE_PAGO);
        when(repository.findById(7L)).thenReturn(Optional.of(reserva));

        assertSame(reserva, service.obtener(7L));
    }

    @Test
    void obtenerInexistenteDevuelveNotFound() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertEstado(HttpStatus.NOT_FOUND, () -> service.obtener(99L));
    }

    // ---------- Cambio de estado (solo entre servicios) ----------

    @Test
    void cambiarEstadoConLaClaveCorrectaActualizaYGuarda() {
        Reserva reserva = reserva(7L, EstadoReserva.COMPROBANTE_ENVIADO);
        when(repository.findById(7L)).thenReturn(Optional.of(reserva));
        when(repository.save(any(Reserva.class))).thenAnswer(inv -> inv.getArgument(0));

        Reserva resultado = service.cambiarEstado(7L, CLAVE_INTERNA, EstadoReserva.CONFIRMADA);

        assertEquals(EstadoReserva.CONFIRMADA, resultado.getEstado());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"clave-incorrecta"})
    void cambiarEstadoConUnaClaveInvalidaDevuelveForbidden(String clave) {
        assertEstado(HttpStatus.FORBIDDEN,
                () -> service.cambiarEstado(7L, clave, EstadoReserva.CONFIRMADA));
        verifyNoInteractions(repository);
    }

    @Test
    void cambiarEstadoSinNuevoEstadoDevuelveBadRequest() {
        assertEstado(HttpStatus.BAD_REQUEST, () -> service.cambiarEstado(7L, CLAVE_INTERNA, null));
        verify(repository, never()).save(any(Reserva.class));
    }

    @Test
    void cambiarEstadoDeUnaReservaInexistenteDevuelveNotFound() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertEstado(HttpStatus.NOT_FOUND,
                () -> service.cambiarEstado(99L, CLAVE_INTERNA, EstadoReserva.RECHAZADA));
        verify(repository, never()).save(any(Reserva.class));
    }
}