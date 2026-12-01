package pe.com.anterza.gestion.ventas.inventario.servicio.venta;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Conexión con la pasarela de pagos Culqi (API v2, ambiente de integración / pruebas).
 *
 * - La llave pública (pk_test_...) se usa en el navegador: el Checkout de Culqi recibe los datos de la tarjeta
 *   y entrega un token de un solo uso (tkn_test_...). El número de la tarjeta nunca pasa por este servidor.
 * - La llave secreta (sk_test_...) es privada: solo vive en el servidor y con ella se crea el cargo
 *   (POST /v2/charges, monto en céntimos).
 * Con llaves de PRUEBA no se cobra dinero real; se prueba con las tarjetas de prueba de Culqi.
 *
 * El token de Culqi solo se puede usar una vez, así que un reintento del mismo pago no duplica el cobro.
 */
@Service
public class PasarelaPagoService {

    private static final Logger log = LoggerFactory.getLogger(PasarelaPagoService.class);
    private static final ParameterizedTypeReference<Map<String, Object>> MAPA = new ParameterizedTypeReference<>() { };
    private static final Pattern TOKEN_VALIDO = Pattern.compile("[A-Za-z0-9_]{5,64}");
    private static final Pattern CORREO_VALIDO = Pattern.compile("[^@\\s]{1,64}@[^@\\s]{1,200}");

    /** Resultado del cobro: id del cargo, estado (approved, rejected, in_process) y detalle (código de rechazo). */
    public record ResultadoPago(String id, String estado, String detalle) {
        public boolean aprobado() {
            return "approved".equals(estado);
        }
    }

    private final RestClient http;
    private final String publicKey;
    private final String secretKey;

    /** Correo que se usa en el cargo cuando el medio de pago (por ejemplo Yape) no entrega el del cliente. */
    @Value("${culqi.correo-por-defecto:ventas@anterza.pe}")
    private String correoPorDefecto = "ventas@anterza.pe";

    public PasarelaPagoService(@Value("${culqi.api-url:https://api.culqi.com/v2}") String apiUrl,
                               @Value("${culqi.public-key:}") String publicKey,
                               @Value("${culqi.secret-key:}") String secretKey) {
        this.publicKey = publicKey == null ? "" : publicKey.trim();
        this.secretKey = secretKey == null ? "" : secretKey.trim();
        this.http = RestClient.builder().baseUrl(apiUrl).build();
    }

    public boolean estaConfigurada() {
        return !publicKey.isEmpty() && !secretKey.isEmpty();
    }

    public String getPublicKey() {
        return publicKey;
    }

    /** Culqi trabaja con enteros en céntimos: S/ 12.50 se envía como 1250. */
    static long aCentimos(BigDecimal monto) {
        return monto.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    /**
     * Crea el cargo con el token de la tarjeta. El monto lo decide el servidor, nunca el navegador.
     * "datosTarjeta" trae el id del token ("token") y el correo del pagador ("email") que entrega el Checkout.
     */
    public ResultadoPago cobrar(BigDecimal monto, Map<String, Object> datosTarjeta, String descripcion, String claveOperacion) {
        String token = texto(datosTarjeta.get("token"));
        String correo = texto(datosTarjeta.get("email")).trim();
        if (correo.isEmpty()) {
            correo = correoPorDefecto;
        }
        if (!TOKEN_VALIDO.matcher(token).matches()) {
            throw new IllegalArgumentException("Los datos de la tarjeta no son válidos. Intente de nuevo.");
        }
        if (!CORREO_VALIDO.matcher(correo).matches()) {
            throw new IllegalArgumentException("Ingrese un correo válido en el formulario de pago.");
        }

        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("amount", aCentimos(monto));
        cuerpo.put("currency_code", "PEN");
        cuerpo.put("email", correo);
        cuerpo.put("source_id", token);
        cuerpo.put("description", recortar(descripcion, 80));

        try {
            Map<String, Object> respuesta = http.post()
                    .uri("/charges")
                    .header("Authorization", "Bearer " + secretKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(cuerpo)
                    .retrieve()
                    .body(MAPA);
            if (respuesta == null) {
                throw new IllegalStateException("La pasarela no respondió.");
            }
            String id = texto(respuesta.get("id"));
            String tipoResultado = respuesta.get("outcome") instanceof Map<?, ?> o ? texto(o.get("type")) : "";
            boolean exitoso = !id.isEmpty() && (tipoResultado.isEmpty() || "venta_exitosa".equals(tipoResultado));
            log.info("Culqi respondió al cargo: operacion={} cargoId={} resultado={}", claveOperacion, id, tipoResultado);
            return new ResultadoPago(id, exitoso ? "approved" : "rejected", tipoResultado);
        } catch (RestClientResponseException ex) {
            String cuerpoError = ex.getResponseBodyAsString();
            log.warn("Culqi rechazó el cargo ({}): operacion={} {}", ex.getStatusCode(), claveOperacion, cuerpoError);
            if (ex.getStatusCode().is4xxClientError()) {
                String motivo = campo(cuerpoError, "decline_code");
                if (motivo.isEmpty()) {
                    motivo = campo(cuerpoError, "code");
                }
                return new ResultadoPago(campo(cuerpoError, "charge_id"), "rejected", motivo);
            }
            throw new IllegalStateException("La pasarela de pagos no está disponible. Intente de nuevo en unos minutos.");
        }
    }

    /** Devuelve el dinero de un cargo ya aprobado (se usa si la venta no se pudo registrar, por ejemplo por falta de stock). */
    public void reembolsar(String idCargo, BigDecimal monto) {
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("amount", aCentimos(monto));
        cuerpo.put("charge_id", idCargo);
        cuerpo.put("reason", "solicitud_comprador");
        try {
            http.post()
                    .uri("/refunds")
                    .header("Authorization", "Bearer " + secretKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(cuerpo)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RuntimeException ex) {
            log.error("No se pudo reembolsar automáticamente el cargo {}. Hágalo desde el CulqiPanel.", idCargo, ex);
        }
    }

    /** Mensaje en español para el motivo de rechazo que informa Culqi. */
    public static String mensajeDeEstado(ResultadoPago pago) {
        String detalle = pago.detalle() == null ? "" : pago.detalle();
        return switch (detalle) {
            case "insufficient_funds" -> "Pago rechazado: fondos insuficientes.";
            case "incorrect_cvv" -> "Pago rechazado: el código de seguridad (CVV) es incorrecto.";
            case "stolen_card", "lost_card", "fraudulent" -> "Pago rechazado por seguridad.";
            case "contact_issuer", "issuer_decline_operation" ->
                    "Pago rechazado: comuníquese con el banco emisor de la tarjeta.";
            case "issuer_not_available", "processing_error" ->
                    "El banco no pudo procesar el pago en este momento. Intente de nuevo.";
            case "invalid_card" -> "Pago rechazado: tarjeta no válida.";
            default -> "in_process".equals(pago.estado()) || "pending".equals(pago.estado())
                    ? "El pago quedó pendiente de aprobación. No se registró la venta."
                    : "El pago fue rechazado. Pruebe con otra tarjeta.";
        };
    }

    /** Lee un campo de texto de un JSON de error sin necesidad de un parser completo. */
    private static String campo(String json, String nombre) {
        if (json == null) {
            return "";
        }
        Matcher m = Pattern.compile("\"" + Pattern.quote(nombre) + "\"\\s*:\\s*\"([^\"\\\\]*)\"").matcher(json);
        return m.find() ? m.group(1) : "";
    }

    private static String recortar(String texto, int max) {
        String t = texto == null ? "" : texto;
        return t.length() <= max ? t : t.substring(0, max);
    }

    private static String texto(Object valor) {
        return valor == null ? "" : valor.toString();
    }
}
