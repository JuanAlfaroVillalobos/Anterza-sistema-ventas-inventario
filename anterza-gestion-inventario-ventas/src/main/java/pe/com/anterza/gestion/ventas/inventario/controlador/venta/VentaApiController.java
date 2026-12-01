package pe.com.anterza.gestion.ventas.inventario.controlador.venta;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.micrometer.core.instrument.MeterRegistry;
import jakarta.validation.Valid;
import pe.com.anterza.gestion.ventas.inventario.modelo.dto.PagoTarjetaRequest;
import pe.com.anterza.gestion.ventas.inventario.modelo.dto.VentaRequest;
import pe.com.anterza.gestion.ventas.inventario.modelo.dto.VentaResponse;
import pe.com.anterza.gestion.ventas.inventario.servicio.venta.PagoVentaService;
import pe.com.anterza.gestion.ventas.inventario.servicio.venta.VentaService;

/** Registro de la venta (JSON). Las validaciones de VentaRequest se aplican con @Valid. */
@RestController
@RequestMapping("/ventas/api")
public class VentaApiController {

    private final VentaService ventaService;
    private final PagoVentaService pagoVentaService;
    private final MeterRegistry metricas;

    public VentaApiController(VentaService ventaService, PagoVentaService pagoVentaService, MeterRegistry metricas) {
        this.ventaService = ventaService;
        this.pagoVentaService = pagoVentaService;
        this.metricas = metricas;
    }

    @PostMapping("/procesar")
    @ResponseStatus(HttpStatus.CREATED)
    public VentaResponse procesar(@Valid @RequestBody VentaRequest request) {
        return registrarMetrica(ventaService.procesarVenta(request));
    }

    /** Venta pagada con tarjeta: cobra en la pasarela (Culqi, modo pruebas) y, si se aprueba, registra la venta. */
    @PostMapping("/pagar-tarjeta")
    @ResponseStatus(HttpStatus.CREATED)
    public VentaResponse pagarConTarjeta(@Valid @RequestBody PagoTarjetaRequest request) {
        return registrarMetrica(pagoVentaService.pagarYRegistrar(request));
    }

    /** Métricas de negocio para el monitoreo: ventas registradas por método de pago y monto vendido. */
    private VentaResponse registrarMetrica(VentaResponse venta) {
        metricas.counter("farmacontrol.ventas.registradas", "metodo", venta.metodoPago()).increment();
        metricas.summary("farmacontrol.ventas.monto", "metodo", venta.metodoPago()).record(venta.total().doubleValue());
        return venta;
    }
}
