package pe.com.anterza.gestion.ventas.inventario.servicio.venta;

import java.math.BigDecimal;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import io.micrometer.core.instrument.MeterRegistry;
import pe.com.anterza.gestion.ventas.inventario.modelo.dto.PagoTarjetaRequest;
import pe.com.anterza.gestion.ventas.inventario.modelo.dto.VentaRequest;
import pe.com.anterza.gestion.ventas.inventario.modelo.dto.VentaResponse;
import pe.com.anterza.gestion.ventas.inventario.servicio.venta.PasarelaPagoService.ResultadoPago;

/**
 * Venta pagada con tarjeta: primero se cobra en la pasarela y, si el pago es aprobado, se registra la venta.
 * Si la venta no se puede registrar (por ejemplo, alguien se llevó el último producto), el pago se reembolsa.
 *
 * Monitoreo: cada resultado se cuenta en la métrica "farmacontrol.pagos.tarjeta" (etiqueta "resultado":
 * aprobado, rechazado o reembolsado) y se escribe en el log con su nivel (INFO, WARN o ERROR).
 */
@Service
public class PagoVentaService {

    private static final Logger log = LoggerFactory.getLogger(PagoVentaService.class);

    private final VentaService ventaService;
    private final PasarelaPagoService pasarela;
    private final MeterRegistry metricas;

    public PagoVentaService(VentaService ventaService, PasarelaPagoService pasarela, MeterRegistry metricas) {
        this.ventaService = ventaService;
        this.pasarela = pasarela;
        this.metricas = metricas;
    }

    public VentaResponse pagarYRegistrar(PagoTarjetaRequest request) {
        if (!pasarela.estaConfigurada()) {
            log.error("Pago con tarjeta solicitado, pero la pasarela no está configurada (faltan CULQI_PUBLIC_KEY / CULQI_SECRET_KEY)");
            throw new IllegalStateException(
                    "La pasarela de pagos no está configurada. Defina CULQI_PUBLIC_KEY y CULQI_SECRET_KEY (llaves de prueba de Culqi).");
        }

        BigDecimal total = ventaService.totalCanasta(request.items());
        ResultadoPago pago = pasarela.cobrar(total, request.datosTarjeta(),
                "Venta FarmaControl", UUID.randomUUID().toString());
        if (!pago.aprobado()) {
            metricas.counter("farmacontrol.pagos.tarjeta", "resultado", "rechazado").increment();
            log.warn("Pago con tarjeta no aprobado: pagoId={} estado={} detalle={} monto={}",
                    pago.id(), pago.estado(), pago.detalle(), total);
            throw new IllegalArgumentException(PasarelaPagoService.mensajeDeEstado(pago));
        }

        try {
            VentaResponse venta = ventaService.procesarVenta(new VentaRequest(request.metodoOTarjeta(), request.items()));
            metricas.counter("farmacontrol.pagos.tarjeta", "resultado", "aprobado").increment();
            log.info("Pago con tarjeta aprobado: pagoId={} ventaId={} monto={}", pago.id(), venta.idVenta(), total);
            return venta;
        } catch (RuntimeException ex) {
            pasarela.reembolsar(pago.id(), total);
            metricas.counter("farmacontrol.pagos.tarjeta", "resultado", "reembolsado").increment();
            log.error("Venta no registrada después de cobrar; se reembolsa el pago pagoId={} monto={}: {}",
                    pago.id(), total, ex.getMessage());
            throw ex;
        }
    }
}
