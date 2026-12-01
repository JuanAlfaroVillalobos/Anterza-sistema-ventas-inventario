package pe.com.anterza.gestion.ventas.inventario.controlador.producto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import pe.com.anterza.gestion.ventas.inventario.dao.ProductoDAO;
import pe.com.anterza.gestion.ventas.inventario.modelo.Categoria;
import pe.com.anterza.gestion.ventas.inventario.modelo.Producto;

/** Pruebas de seguridad de la imagen generada: evita XSS en el SVG y rechaza códigos con rutas peligrosas. */
class ImagenProductoSeguridadTest {

    private Producto producto(String nombre) {
        Categoria categoria = new Categoria();
        categoria.setNombre("Analgésicos");
        Producto p = new Producto();
        p.setCodigo("PR-001");
        p.setNombre(nombre);
        p.setCategoria(categoria);
        p.setPrecioVenta(new BigDecimal("10.00"));
        return p;
    }

    @Test
    @DisplayName("El SVG escapa el HTML del nombre del producto (sin XSS)")
    void escapaHtmlDelNombre() throws IOException {
        ProductoDAO dao = mock(ProductoDAO.class);
        when(dao.buscarPorCodigoConCategoria("PR-001"))
                .thenReturn(Optional.of(producto("<script>alert(1)</script> \"x\" & y")));

        ResponseEntity<byte[]> respuesta = new ImagenProductoController(dao).imagen("PR-001");

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        String svg = new String(respuesta.getBody(), StandardCharsets.UTF_8);
        assertThat(svg).doesNotContain("<script>");
        assertThat(svg).contains("&lt;script&gt;");
    }

    @Test
    @DisplayName("Un código con ruta relativa o caracteres extraños devuelve 404")
    void rechazaCodigosPeligrosos() throws IOException {
        ImagenProductoController controlador = new ImagenProductoController(mock(ProductoDAO.class));

        assertThat(controlador.imagen("../application").getStatusCode().value()).isEqualTo(404);
        assertThat(controlador.imagen("PR 001; DROP").getStatusCode().value()).isEqualTo(404);
    }

    @Test
    @DisplayName("Un código que no existe en la base devuelve 404")
    void productoInexistente() throws IOException {
        ProductoDAO dao = mock(ProductoDAO.class);
        when(dao.buscarPorCodigoConCategoria("PR-999")).thenReturn(Optional.empty());

        assertThat(new ImagenProductoController(dao).imagen("PR-999").getStatusCode().value()).isEqualTo(404);
    }
}
