package pe.com.anterza.gestion.ventas.inventario.modelo.dto;

import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Datos que envía la pantalla al pagar con tarjeta en la pasarela.
 * "datosTarjeta" es lo que entrega el Checkout seguro de Culqi (id del token de la tarjeta en "token" y
 * correo del pagador en "email"). Nunca viaja el número de la tarjeta. El monto NO se envía: lo calcula el servidor.
 * "metodoPago" es TARJETA o YAPE (Yape con la pasarela); si no se envía, se toma TARJETA.
 */
public record PagoTarjetaRequest(

        @NotEmpty(message = "La canasta está vacía.")
        @Size(max = 100, message = "La venta no puede tener más de 100 productos distintos.")
        @Valid
        List<ItemVentaRequest> items,

        @NotNull(message = "Faltan los datos de la tarjeta.")
        Map<String, Object> datosTarjeta,

        @Pattern(regexp = "TARJETA|YAPE", message = "El método de pago no es válido.")
        String metodoPago) {

    /** Pago con tarjeta (método por defecto). */
    public PagoTarjetaRequest(List<ItemVentaRequest> items, Map<String, Object> datosTarjeta) {
        this(items, datosTarjeta, "TARJETA");
    }

    /** Método con el que se registra la venta: TARJETA si no se indicó otro. */
    public String metodoOTarjeta() {
        return metodoPago == null || metodoPago.isBlank() ? "TARJETA" : metodoPago;
    }
}
