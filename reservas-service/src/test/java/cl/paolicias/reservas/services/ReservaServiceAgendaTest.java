package cl.paolicias.reservas.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cl.paolicias.reservas.client.CatalogoClient;
import cl.paolicias.reservas.dto.AgendaItem;
import cl.paolicias.reservas.entities.EstadoReserva;
import cl.paolicias.reservas.entities.Reserva;
import cl.paolicias.reservas.repository.ReservaRepository;
import java.lang.reflect.RecordComponent;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReservaServiceAgendaTest {

    private static final ZoneId ZONA = ZoneId.of("America/Santiago");

    @Mock
    private ReservaRepository repository;

    @Mock
    private CatalogoClient catalogoClient;

    @InjectMocks
    private ReservaServiceImpl service;

    private static Reserva confirmada(Long id, LocalDate fecha, String horario) {
        Reserva reserva = new Reserva();
        reserva.setId(id);
        reserva.setFecha(fecha);
        reserva.setHorario(horario);
        reserva.setProductoNombre("Torta");
        reserva.setAsistentes(30);
        reserva.setObservaciones("Sin mani");
        reserva.setClienteEmail("ana@correo.cl");
        reserva.setTelefono("912345678");
        reserva.setTotal(60000);
        reserva.setAbono(30000);
        reserva.setEstado(EstadoReserva.CONFIRMADA);
        return reserva;
    }

    @Test
    void laAgendaSeOrdenaPorFechaYLuegoPorHorarioDelDia() {
        LocalDate hoy = LocalDate.now(ZONA);
        Reserva noche = confirmada(1L, hoy.plusDays(2), "Noche");
        Reserva tarde = confirmada(2L, hoy.plusDays(1), "Tarde");
        Reserva manana = confirmada(3L, hoy.plusDays(1), "Mañana");
        when(repository.findByEstadoAndFechaGreaterThanEqual(eq(EstadoReserva.CONFIRMADA), any(LocalDate.class)))
                .thenReturn(List.of(noche, tarde, manana));

        List<AgendaItem> agenda = service.agenda();

        assertEquals(List.of(3L, 2L, 1L), agenda.stream().map(AgendaItem::id).toList());
    }

    @Test
    void laAgendaSoloPideReservasConfirmadasDesdeHoy() {
        List<AgendaItem> agenda = service.agenda();

        ArgumentCaptor<LocalDate> desde = ArgumentCaptor.forClass(LocalDate.class);
        verify(repository).findByEstadoAndFechaGreaterThanEqual(eq(EstadoReserva.CONFIRMADA), desde.capture());
        assertEquals(LocalDate.now(ZONA), desde.getValue());
        assertTrue(agenda.isEmpty());
    }

    @Test
    void laAgendaConservaLasObservacionesDelEvento() {
        LocalDate fecha = LocalDate.now(ZONA).plusDays(3);
        when(repository.findByEstadoAndFechaGreaterThanEqual(eq(EstadoReserva.CONFIRMADA), any(LocalDate.class)))
                .thenReturn(List.of(confirmada(9L, fecha, "Tarde")));

        AgendaItem item = service.agenda().get(0);

        assertEquals("Sin mani", item.observaciones());
        assertEquals(30, item.asistentes());
        assertEquals("Torta", item.productoNombre());
        assertEquals(fecha, item.fecha());
    }

    @Test
    void laAgendaNoExponeContactoNiMontos() {
        List<String> campos = Arrays.stream(AgendaItem.class.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();

        assertFalse(campos.contains("clienteEmail"));
        assertFalse(campos.contains("telefono"));
        assertFalse(campos.contains("total"));
        assertFalse(campos.contains("abono"));
    }
}