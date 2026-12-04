package cl.paolicias.reservas.dto;

import java.time.LocalDate;

public record AgendaItem(
        Long id,
        LocalDate fecha,
        String horario,
        String productoNombre,
        Integer asistentes,
        String observaciones) {
}
