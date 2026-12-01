package pe.com.anterza.gestion.ventas.inventario.servicio.venta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pe.com.anterza.gestion.ventas.inventario.servicio.venta.PasarelaPagoService.ResultadoPago;

/** Pruebas unitarias de las partes de la pasarela que no necesitan red. */
class PasarelaPagoServiceTest {

    @Test
    @DisplayName("Sin claves la pasarela se considera no configurada")
    void sinClaves() {
        PasarelaPagoService sinClaves = new PasarelaPagoService("http://localhost", "", "");
        assertThat(sinClaves.estaConfigurada()).isFalse();
    }

    @Test
    @DisplayName("Con clave pública y access token la pasarela está configurada")
    void conClaves() {
        PasarelaPagoService conClaves = new PasarelaPagoService("http://localhost", "pk_test_abc", "sk_test_abc");
        assertThat(conClaves.estaConfigurada()).isTrue();
        assertThat(conClaves.getPublicKey()).isEqualTo("pk_test_abc");
    }

    @Test
    @DisplayName("Culqi recibe el monto en céntimos enteros")
    void montoEnCentimos() {
        assertThat(PasarelaPagoService.aCentimos(new BigDecimal("12.50"))).isEqualTo(1250L);
        assertThat(PasarelaPagoService.aCentimos(new BigDecimal("37"))).isEqualTo(3700L);
        assertThat(PasarelaPagoService.aCentimos(new BigDecimal("0.01"))).isEqualTo(1L);
    }

    @Test
    @DisplayName("Un token o correo inválido se rechaza antes de llamar a Culqi")
    void datosInvalidosNoLlegaAlaPasarela() {
        PasarelaPagoService p = new PasarelaPagoService("http://localhost:1", "pk_test_abc", "sk_test_abc");
        assertThatThrownBy(() -> p.cobrar(new BigDecimal("10.00"),
                Map.of("token", "tkn' OR '1'='1", "email", "a@b.pe"), "Venta", "op-1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> p.cobrar(new BigDecimal("10.00"),
                Map.of("token", "tkn_test_abc123", "email", "no-es-correo"), "Venta", "op-2"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Solo el estado approved cuenta como pago aprobado")
    void soloApprovedEsAprobado() {
        assertThat(new ResultadoPago("1", "approved", "accredited").aprobado()).isTrue();
        assertThat(new ResultadoPago("2", "rejected", "x").aprobado()).isFalse();
        assertThat(new ResultadoPago("3", "in_process", "x").aprobado()).isFalse();
    }

    @Test
    @DisplayName("Los motivos de rechazo se traducen a mensajes en español")
    void mensajesDeRechazo() {
        assertThat(PasarelaPagoService.mensajeDeEstado(new ResultadoPago("1", "rejected", "insufficient_funds")))
                .contains("fondos insuficientes");
        assertThat(PasarelaPagoService.mensajeDeEstado(new ResultadoPago("4", "rejected", "incorrect_cvv")))
                .contains("CVV");
        assertThat(PasarelaPagoService.mensajeDeEstado(new ResultadoPago("5", "rejected", "stolen_card")))
                .contains("seguridad");
        assertThat(PasarelaPagoService.mensajeDeEstado(new ResultadoPago("2", "in_process", "pending_contingency")))
                .contains("pendiente");
        assertThat(PasarelaPagoService.mensajeDeEstado(new ResultadoPago("3", "rejected", "otro")))
                .contains("rechazado");
    }
}
