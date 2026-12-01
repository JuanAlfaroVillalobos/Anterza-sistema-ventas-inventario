package pe.com.anterza.gestion.ventas.inventario.modelo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import pe.com.anterza.gestion.ventas.inventario.modelo.dto.ItemVentaRequest;
import pe.com.anterza.gestion.ventas.inventario.modelo.dto.VentaRequest;

/**
 * Pruebas de seguridad de entrada: el servidor rechaza datos manipulados antes de tocar la base de datos
 * (método de pago inventado o con texto de inyección SQL, cantidades fuera de rango, canasta vacía).
 */
class VentaRequestSeguridadTest {

    static ValidatorFactory fabrica;
    static Validator validador;

    @BeforeAll
    static void iniciar() {
        fabrica = Validation.buildDefaultValidatorFactory();
        validador = fabrica.getValidator();
    }

    @AfterAll
    static void cerrar() {
        fabrica.close();
    }

    private Set<ConstraintViolation<VentaRequest>> validar(String metodo, List<ItemVentaRequest> items) {
        return validador.validate(new VentaRequest(metodo, items));
    }

    @Test
    @DisplayName("Una venta normal es válida")
    void ventaValida() {
        assertThat(validar("EFECTIVO", List.of(new ItemVentaRequest(1, 3)))).isEmpty();
    }

    @Test
    @DisplayName("Rechaza un método de pago inventado")
    void metodoInventado() {
        assertThat(validar("BITCOIN", List.of(new ItemVentaRequest(1, 1)))).isNotEmpty();
    }

    @Test
    @DisplayName("Rechaza texto de inyección SQL en el método de pago")
    void inyeccionSql() {
        assertThat(validar("EFECTIVO'; DROP TABLE venta;--", List.of(new ItemVentaRequest(1, 1)))).isNotEmpty();
    }

    @Test
    @DisplayName("Rechaza una canasta vacía")
    void canastaVacia() {
        assertThat(validar("YAPE", List.of())).isNotEmpty();
    }

    @Test
    @DisplayName("Rechaza cantidades en cero, negativas o excesivas")
    void cantidadesFueraDeRango() {
        assertThat(validar("PLIN", List.of(new ItemVentaRequest(1, 0)))).isNotEmpty();
        assertThat(validar("PLIN", List.of(new ItemVentaRequest(1, -5)))).isNotEmpty();
        assertThat(validar("PLIN", List.of(new ItemVentaRequest(1, 1000)))).isNotEmpty();
        assertThat(validar("PLIN", List.of(new ItemVentaRequest(1, 11)))).isNotEmpty();
        assertThat(validar("PLIN", List.of(new ItemVentaRequest(1, 10)))).isEmpty();
    }

    @Test
    @DisplayName("Rechaza un ítem sin producto")
    void itemSinProducto() {
        assertThat(validar("TARJETA", List.of(new ItemVentaRequest(null, 1)))).isNotEmpty();
    }
}
