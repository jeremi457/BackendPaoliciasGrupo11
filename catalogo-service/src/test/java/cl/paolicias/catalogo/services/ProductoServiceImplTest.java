package cl.paolicias.catalogo.services;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cl.paolicias.catalogo.dto.ActivoRequest;
import cl.paolicias.catalogo.dto.ProductoRequest;
import cl.paolicias.catalogo.entities.ImagenProducto;
import cl.paolicias.catalogo.entities.Producto;
import cl.paolicias.catalogo.repository.ImagenProductoRepository;
import cl.paolicias.catalogo.repository.ProductoRepository;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class ProductoServiceImplTest {

    private static final long MAX_BYTES = 5L * 1024 * 1024;

    @Mock
    private ProductoRepository repository;

    @Mock
    private ImagenProductoRepository imagenRepository;

    @InjectMocks
    private ProductoServiceImpl service;

    private static ProductoRequest request(String nombre, Integer precio, String imagen) {
        return new ProductoRequest(nombre, precio, imagen);
    }

    private static void assertEstado(HttpStatus esperado, Executable accion) {
        ResponseStatusException error = assertThrows(ResponseStatusException.class, accion);
        assertEquals(esperado, error.getStatusCode());
    }

    // ---------- Consultas ----------

    @Test
    void listarActivosDevuelveLoQueEntregaElRepositorio() {
        Producto torta = new Producto(1L, "Torta", 20000, "torta", true);
        when(repository.findByActivoTrueOrderByIdAsc()).thenReturn(List.of(torta));

        List<Producto> resultado = service.listarActivos();

        assertEquals(1, resultado.size());
        assertSame(torta, resultado.get(0));
    }

    @Test
    void listarTodosIncluyeLosInactivos() {
        Producto activo = new Producto(1L, "Torta", 20000, "torta", true);
        Producto inactivo = new Producto(2L, "Mesa", 30000, "mesa", false);
        when(repository.findAllByOrderByIdAsc()).thenReturn(List.of(activo, inactivo));

        assertEquals(2, service.listarTodos().size());
    }

    @Test
    void obtenerDevuelveElProductoExistente() {
        Producto torta = new Producto(1L, "Torta", 20000, "torta", true);
        when(repository.findById(1L)).thenReturn(Optional.of(torta));

        assertSame(torta, service.obtener(1L));
    }

    @Test
    void obtenerInexistenteDevuelveNotFound() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertEstado(HttpStatus.NOT_FOUND, () -> service.obtener(99L));
    }

    // ---------- Crear ----------

    @Test
    void crearGuardaUnProductoActivoConElNombreRecortado() {
        when(repository.save(any(Producto.class))).thenAnswer(inv -> inv.getArgument(0));

        Producto creado = service.crear(request("  Torta de chocolate  ", 20000, "torta"));

        assertEquals("Torta de chocolate", creado.getNombre());
        assertEquals(20000, creado.getPrecioBase());
        assertEquals("torta", creado.getImagen());
        assertTrue(creado.getActivo());
    }

    @Test
    void crearAceptaLosLimitesDeNombreYPrecio() {
        when(repository.save(any(Producto.class))).thenAnswer(inv -> inv.getArgument(0));

        Producto creado = service.crear(request("a".repeat(40), 9_999_999, "cup"));

        assertEquals(40, creado.getNombre().length());
        assertEquals(9_999_999, creado.getPrecioBase());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void crearConNombreVacioDevuelveBadRequest(String nombre) {
        assertEstado(HttpStatus.BAD_REQUEST, () -> service.crear(request(nombre, 20000, "torta")));
        verify(repository, never()).save(any(Producto.class));
    }

    @Test
    void crearConNombreDeMasDe40CaracteresDevuelveBadRequest() {
        assertEstado(HttpStatus.BAD_REQUEST,
                () -> service.crear(request("a".repeat(41), 20000, "torta")));
        verify(repository, never()).save(any(Producto.class));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 10_000_000})
    void crearConPrecioFueraDeRangoDevuelveBadRequest(int precio) {
        assertEstado(HttpStatus.BAD_REQUEST, () -> service.crear(request("Torta", precio, "torta")));
        verify(repository, never()).save(any(Producto.class));
    }

    @Test
    void crearSinPrecioDevuelveBadRequest() {
        assertEstado(HttpStatus.BAD_REQUEST, () -> service.crear(request("Torta", null, "torta")));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"pizza", "TORTA"})
    void crearConImagenNoPermitidaDevuelveBadRequest(String imagen) {
        assertEstado(HttpStatus.BAD_REQUEST, () -> service.crear(request("Torta", 20000, imagen)));
        verify(repository, never()).save(any(Producto.class));
    }

    // ---------- Actualizar y activar ----------

    @Test
    void actualizarModificaLosCamposYGuarda() {
        Producto existente = new Producto(1L, "Torta vieja", 15000, "torta", true);
        when(repository.findById(1L)).thenReturn(Optional.of(existente));
        when(repository.save(any(Producto.class))).thenAnswer(inv -> inv.getArgument(0));

        Producto actualizado = service.actualizar(1L, request(" Torta nueva ", 22000, "cup"));

        assertEquals("Torta nueva", actualizado.getNombre());
        assertEquals(22000, actualizado.getPrecioBase());
        assertEquals("cup", actualizado.getImagen());
    }

    @Test
    void actualizarUnProductoInexistenteDevuelveNotFound() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertEstado(HttpStatus.NOT_FOUND, () -> service.actualizar(99L, request("Torta", 20000, "torta")));
        verify(repository, never()).save(any(Producto.class));
    }

    @Test
    void actualizarConDatosInvalidosNoConsultaNiGuarda() {
        assertEstado(HttpStatus.BAD_REQUEST, () -> service.actualizar(1L, request("", 20000, "torta")));
        verify(repository, never()).findById(any());
        verify(repository, never()).save(any(Producto.class));
    }

    @Test
    void cambiarActivoDesactivaElProducto() {
        Producto existente = new Producto(1L, "Torta", 20000, "torta", true);
        when(repository.findById(1L)).thenReturn(Optional.of(existente));
        when(repository.save(any(Producto.class))).thenAnswer(inv -> inv.getArgument(0));

        Producto resultado = service.cambiarActivo(1L, new ActivoRequest(false));

        assertFalse(resultado.getActivo());
    }

    @Test
    void cambiarActivoSinValorDevuelveBadRequest() {
        assertEstado(HttpStatus.BAD_REQUEST, () -> service.cambiarActivo(1L, new ActivoRequest(null)));
        verify(repository, never()).save(any(Producto.class));
    }

    // ---------- Fotos ----------

    @Test
    void guardarImagenSinArchivoDevuelveBadRequest() {
        assertEstado(HttpStatus.BAD_REQUEST, () -> service.guardarImagen(1L, null));
    }

    @Test
    void guardarImagenConArchivoVacioDevuelveBadRequest() {
        MultipartFile vacio = new MockMultipartFile("archivo", new byte[0]);

        assertEstado(HttpStatus.BAD_REQUEST, () -> service.guardarImagen(1L, vacio));
    }

    @Test
    void guardarImagenDeMasDe5MbDevuelveBadRequest() {
        MultipartFile grande = mock(MultipartFile.class);
        when(grande.isEmpty()).thenReturn(false);
        when(grande.getSize()).thenReturn(MAX_BYTES + 1);

        assertEstado(HttpStatus.BAD_REQUEST, () -> service.guardarImagen(1L, grande));
        verify(imagenRepository, never()).save(any(ImagenProducto.class));
    }

    @Test
    void guardarImagenQueNoEsJpgNiPngDevuelveBadRequest() {
        MultipartFile gif = new MockMultipartFile("archivo", "foto.gif", "image/gif", new byte[] {1, 2, 3});

        assertEstado(HttpStatus.BAD_REQUEST, () -> service.guardarImagen(1L, gif));
        verify(imagenRepository, never()).save(any(ImagenProducto.class));
    }

    @Test
    void guardarImagenDeUnProductoInexistenteDevuelveNotFound() {
        MultipartFile foto = new MockMultipartFile("archivo", "foto.jpg", "image/jpeg", new byte[] {1, 2, 3});
        when(repository.findById(9L)).thenReturn(Optional.empty());

        assertEstado(HttpStatus.NOT_FOUND, () -> service.guardarImagen(9L, foto));
        verify(imagenRepository, never()).save(any(ImagenProducto.class));
    }

    @Test
    void guardarImagenConErrorDeLecturaDevuelveErrorInterno() throws IOException {
        MultipartFile defectuoso = mock(MultipartFile.class);
        when(defectuoso.isEmpty()).thenReturn(false);
        when(defectuoso.getSize()).thenReturn(10L);
        when(defectuoso.getContentType()).thenReturn("image/png");
        when(defectuoso.getBytes()).thenThrow(new IOException("fallo de lectura"));
        when(repository.findById(1L)).thenReturn(Optional.of(new Producto(1L, "Torta", 20000, "torta", true)));

        assertEstado(HttpStatus.INTERNAL_SERVER_ERROR, () -> service.guardarImagen(1L, defectuoso));
    }

    @Test
    void guardarImagenCreaLaFotoYMarcaElProductoConFoto() {
        byte[] bytes = {10, 20, 30};
        MultipartFile foto = new MockMultipartFile("archivo", "foto.jpg", "image/jpeg", bytes);
        Producto producto = new Producto(1L, "Torta", 20000, "torta", true);
        when(repository.findById(1L)).thenReturn(Optional.of(producto));
        when(imagenRepository.findByProductoId(1L)).thenReturn(Optional.empty());
        when(repository.save(any(Producto.class))).thenAnswer(inv -> inv.getArgument(0));

        Producto resultado = service.guardarImagen(1L, foto);

        ArgumentCaptor<ImagenProducto> captor = ArgumentCaptor.forClass(ImagenProducto.class);
        verify(imagenRepository).save(captor.capture());
        assertEquals(1L, captor.getValue().getProductoId());
        assertEquals("image/jpeg", captor.getValue().getContentType());
        assertArrayEquals(bytes, captor.getValue().getDatos());
        assertEquals("foto", resultado.getImagen());
    }

    @Test
    void guardarImagenReemplazaLaFotoAnterior() {
        byte[] nuevos = {7, 8, 9};
        MultipartFile foto = new MockMultipartFile("archivo", "nueva.png", "image/png", nuevos);
        Producto producto = new Producto(1L, "Torta", 20000, "foto", true);
        ImagenProducto anterior = new ImagenProducto();
        anterior.setProductoId(1L);
        anterior.setContentType("image/jpeg");
        anterior.setDatos(new byte[] {1});
        when(repository.findById(1L)).thenReturn(Optional.of(producto));
        when(imagenRepository.findByProductoId(1L)).thenReturn(Optional.of(anterior));
        when(repository.save(any(Producto.class))).thenAnswer(inv -> inv.getArgument(0));

        service.guardarImagen(1L, foto);

        verify(imagenRepository).save(anterior);
        assertEquals("image/png", anterior.getContentType());
        assertArrayEquals(nuevos, anterior.getDatos());
    }

    @Test
    void obtenerImagenDevuelveLaFotoGuardada() {
        ImagenProducto imagen = new ImagenProducto();
        imagen.setProductoId(1L);
        when(imagenRepository.findByProductoId(1L)).thenReturn(Optional.of(imagen));

        assertSame(imagen, service.obtenerImagen(1L));
    }

    @Test
    void obtenerImagenDeUnProductoSinFotoDevuelveNotFound() {
        when(imagenRepository.findByProductoId(1L)).thenReturn(Optional.empty());

        assertEstado(HttpStatus.NOT_FOUND, () -> service.obtenerImagen(1L));
    }
}