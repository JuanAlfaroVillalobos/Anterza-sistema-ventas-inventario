package pe.com.anterza.gestion.ventas.inventario.servicio.venta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import pe.com.anterza.gestion.ventas.inventario.modelo.dto.ItemVentaRequest;
import pe.com.anterza.gestion.ventas.inventario.modelo.dto.PagoTarjetaRequest;
import pe.com.anterza.gestion.ventas.inventario.modelo.dto.VentaRequest;
import pe.com.anterza.gestion.ventas.inventario.modelo.dto.VentaResponse;
import pe.com.anterza.gestion.ventas.inventario.servicio.venta.PasarelaPagoService.ResultadoPago;

/** Pruebas unitarias del pago con tarjeta: la pasarela y la venta se simulan con Mockito (sin red ni base de datos). */
@ExtendWith(MockitoExtension.class)
class PagoVentaServiceTest {

    @Mock VentaService ventaService;
    @Mock PasarelaPagoService pasarela;

    SimpleMeterRegistry metricas;
    PagoVentaService servicio;
    PagoTarjetaRequest pedido;

    @BeforeEach
    void preparar() {
        metricas = new SimpleMeterRegistry();
        servicio = new PagoVentaService(ventaService, pasarela, metricas);
        pedido = new PagoTarjetaRequest(List.of(new ItemVentaRequest(1, 2)), Map.of("token", "tok_prueba"));
    }

    private double contador(String resultado) {
        return metricas.counter("farmacontrol.pagos.tarjeta", "resultado", resultado).count();
    }

    @Test
    @DisplayName("Pago aprobado: registra la venta con método TARJETA y cuenta la métrica")
    void pagoAprobado() {
        when(pasarela.estaConfigurada()).thenReturn(true);
        when(ventaService.totalCanasta(pedido.items())).thenReturn(new BigDecimal("37.00"));
        when(pasarela.cobrar(any(), any(), anyString(), anyString()))
                .thenReturn(new ResultadoPago("123", "approved", "accredited"));
        VentaResponse esperada = new VentaResponse(7, "TARJETA", new BigDecimal("31.36"),
                new BigDecimal("5.64"), new BigDecimal("37.00"));
        when(ventaService.procesarVenta(any(VentaRequest.class))).thenReturn(esperada);

        VentaResponse resultado = servicio.pagarYRegistrar(pedido);

        assertThat(resultado.idVenta()).isEqualTo(7);
        assertThat(resultado.metodoPago()).isEqualTo("TARJETA");
        verify(pasarela, never()).reembolsar(anyString(), any());
        assertThat(contador("aprobado")).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Pago rechazado: no se registra la venta y se informa el motivo")
    void pagoRechazado() {
        when(pasarela.estaConfigurada()).thenReturn(true);
        when(ventaService.totalCanasta(pedido.items())).thenReturn(new BigDecimal("37.00"));
        when(pasarela.cobrar(any(), any(), anyString(), anyString()))
                .thenReturn(new ResultadoPago("124", "rejected", "insufficient_funds"));

        assertThatThrownBy(() -> servicio.pagarYRegistrar(pedido))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("fondos insuficientes");

        verify(ventaService, never()).procesarVenta(any());
        assertThat(contador("rechazado")).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Pago con Yape por la pasarela: la venta se registra con método YAPE")
    void pagoConYape() {
        PagoTarjetaRequest yape = new PagoTarjetaRequest(List.of(new ItemVentaRequest(1, 2)),
                Map.of("token", "ype_test_abc123"), "YAPE");
        when(pasarela.estaConfigurada()).thenReturn(true);
        when(ventaService.totalCanasta(yape.items())).thenReturn(new BigDecimal("37.00"));
        when(pasarela.cobrar(any(), any(), anyString(), anyString()))
                .thenReturn(new ResultadoPago("124", "approved", ""));
        when(ventaService.procesarVenta(any(VentaRequest.class))).thenReturn(new VentaResponse(8, "YAPE",
                new BigDecimal("31.36"), new BigDecimal("5.64"), new BigDecimal("37.00")));

        VentaResponse resultado = servicio.pagarYRegistrar(yape);

        assertThat(resultado.metodoPago()).isEqualTo("YAPE");
        verify(ventaService).procesarVenta(new VentaRequest("YAPE", yape.items()));
    }

    @Test
    @DisplayName("Sin método indicado, el pago de la pasarela se toma como TARJETA")
    void metodoPorDefectoEsTarjeta() {
        assertThat(pedido.metodoOTarjeta()).isEqualTo("TARJETA");
    }

    @Test
    @DisplayName("Si la venta falla después de cobrar (por ejemplo sin stock), el pago se reembolsa")
    void reembolsaSiFallaLaVenta() {
        when(pasarela.estaConfigurada()).thenReturn(true);
        when(ventaService.totalCanasta(pedido.items())).thenReturn(new BigDecimal("37.00"));
        when(pasarela.cobrar(any(), any(), anyString(), anyString()))
                .thenReturn(new ResultadoPago("125", "approved", "accredited"));
        when(ventaService.procesarVenta(any(VentaRequest.class))).thenThrow(new IllegalStateException("sin stock"));

        assertThatThrownBy(() -> servicio.pagarYRegistrar(pedido))
                .isInstanceOf(IllegalStateException.class);

        verify(pasarela).reembolsar("125", new BigDecimal("37.00"));
        assertThat(contador("reembolsado")).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Sin credenciales de la pasarela no se cobra nada")
    void pasarelaSinConfigurar() {
        when(pasarela.estaConfigurada()).thenReturn(false);

        assertThatThrownBy(() -> servicio.pagarYRegistrar(pedido))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("no está configurada");

        verify(pasarela, never()).cobrar(any(), any(), anyString(), anyString());
    }
}
