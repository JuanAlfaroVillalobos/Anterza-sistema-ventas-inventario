package pe.com.anterza.gestion.ventas.inventario.controlador.producto;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import org.springframework.core.io.ClassPathResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import pe.com.anterza.gestion.ventas.inventario.dao.ProductoDAO;
import pe.com.anterza.gestion.ventas.inventario.modelo.Producto;

/**
 * Imagen de cada producto: /productos/imagen/{codigo}
 *
 * 1) Si el producto tiene un link de foto guardado en la base de datos (columna imagen_url: Cloudinary o un
 *    link https), se redirige a esa foto.
 * 2) Si existe una foto real en src/main/resources/static/img/productos/{codigo}.png (o .jpg, .jpeg, .webp), se usa esa.
 * 3) Si no, se dibuja una ilustración del producto (caja de medicamento con su nombre y categoría), en formato SVG.
 *    El color cambia según la categoría. No hace falta guardar nada en la base de datos.
 */
@RestController
public class ImagenProductoController {

    private static final Pattern CODIGO_VALIDO = Pattern.compile("[A-Za-z0-9_-]{1,20}");
    private static final String[] EXTENSIONES = { "png", "jpg", "jpeg", "webp" };
    private static final MediaType[] TIPOS = {
            MediaType.IMAGE_PNG, MediaType.IMAGE_JPEG, MediaType.IMAGE_JPEG, MediaType.parseMediaType("image/webp") };

    private final ProductoDAO productoDAO;

    public ImagenProductoController(ProductoDAO productoDAO) {
        this.productoDAO = productoDAO;
    }

    @GetMapping("/productos/imagen/{codigo}")
    public ResponseEntity<byte[]> imagen(@PathVariable String codigo) throws IOException {
        if (!CODIGO_VALIDO.matcher(codigo).matches()) {
            return ResponseEntity.notFound().build();
        }

        Optional<Producto> producto = productoDAO.buscarPorCodigoConCategoria(codigo);

        // 1) Link de la foto guardado en la base de datos (solo https)
        String url = producto.map(Producto::getImagenUrl).orElse(null);
        if (url != null && url.startsWith("https://")) {
            try {
                return ResponseEntity.status(HttpStatus.FOUND)
                        .location(URI.create(url))
                        .cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePublic())
                        .build();
            } catch (IllegalArgumentException linkMalformado) {
                // link con caracteres inválidos: se usa la ilustración
            }
        }

        // 2) Foto real, si el equipo la agregó a static/img/productos/
        for (int i = 0; i < EXTENSIONES.length; i++) {
            ClassPathResource foto = new ClassPathResource("static/img/productos/" + codigo + "." + EXTENSIONES[i]);
            if (foto.exists()) {
                return respuesta(foto.getContentAsByteArray(), TIPOS[i]);
            }
        }

        // 3) Ilustración generada
        return producto
                .map(p -> respuesta(dibujar(p).getBytes(StandardCharsets.UTF_8), MediaType.parseMediaType("image/svg+xml")))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private ResponseEntity<byte[]> respuesta(byte[] contenido, MediaType tipo) {
        return ResponseEntity.ok()
                .contentType(tipo)
                .cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePublic())
                .body(contenido);
    }

    /** Dibuja una caja de medicamento con una cápsula al lado. El tono depende de la categoría. */
    private String dibujar(Producto p) {
        String categoria = p.getCategoria().getNombre();
        int tono = Math.floorMod(categoria.toLowerCase().hashCode(), 360);
        String fondoClaro = "hsl(" + tono + ",60%,94%)";
        String fondoMedio = "hsl(" + tono + ",55%,86%)";
        String color = "hsl(" + tono + ",60%,36%)";
        String colorOscuro = "hsl(" + tono + ",65%,24%)";

        StringBuilder lineas = new StringBuilder();
        List<String> partes = partir(p.getNombre(), 17, 3);
        for (int i = 0; i < partes.size(); i++) {
            lineas.append("<text x=\"200\" y=\"").append(150 + i * 20)
                    .append("\" text-anchor=\"middle\" font-family=\"Arial,Helvetica,sans-serif\" font-size=\"15\" font-weight=\"700\" fill=\"")
                    .append(colorOscuro).append("\">").append(escapar(partes.get(i))).append("</text>");
        }

        return """
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 400 300" role="img" aria-label="%s">
                  <defs>
                    <linearGradient id="fondo" x1="0" y1="0" x2="1" y2="1">
                      <stop offset="0" stop-color="%s"/><stop offset="1" stop-color="%s"/>
                    </linearGradient>
                  </defs>
                  <rect width="400" height="300" fill="url(#fondo)"/>
                  <ellipse cx="200" cy="268" rx="120" ry="12" fill="rgba(0,0,0,.10)"/>
                  <!-- cápsula -->
                  <g transform="rotate(-28 322 215)">
                    <rect x="288" y="196" width="68" height="38" rx="19" fill="#ffffff" stroke="%s" stroke-width="3"/>
                    <path d="M322 196 h15 a19 19 0 0 1 0 38 h-15 z" fill="%s"/>
                  </g>
                  <!-- caja -->
                  <rect x="110" y="40" width="180" height="220" rx="14" fill="#ffffff" stroke="%s" stroke-width="3"/>
                  <path d="M110 54 a14 14 0 0 1 14 -14 h152 a14 14 0 0 1 14 14 v36 h-180 z" fill="%s"/>
                  <circle cx="200" cy="65" r="17" fill="#ffffff"/>
                  <path d="M194 65 h12 M200 59 v12" stroke="%s" stroke-width="5" stroke-linecap="round"/>
                  %s
                  <rect x="140" y="226" width="120" height="22" rx="11" fill="%s"/>
                  <text x="200" y="241" text-anchor="middle" font-family="Arial,Helvetica,sans-serif" font-size="11" font-weight="700" fill="#ffffff">%s</text>
                </svg>
                """.formatted(escapar(p.getNombre()), fondoClaro, fondoMedio, color, color, color, color, color,
                lineas, color, escapar(recortar(categoria.toUpperCase(), 18)));
    }

    /** Divide el nombre en líneas de hasta "ancho" letras (máximo "maxLineas"; si sobra texto, termina en "..."). */
    private List<String> partir(String texto, int ancho, int maxLineas) {
        List<String> lineas = new ArrayList<>();
        StringBuilder actual = new StringBuilder();
        for (String palabra : texto.trim().split("\\s+")) {
            String candidata = actual.isEmpty() ? palabra : actual + " " + palabra;
            if (candidata.length() <= ancho) {
                actual = new StringBuilder(candidata);
            } else {
                if (!actual.isEmpty()) {
                    lineas.add(actual.toString());
                }
                actual = new StringBuilder(recortar(palabra, ancho));
            }
        }
        if (!actual.isEmpty()) {
            lineas.add(actual.toString());
        }
        if (lineas.size() > maxLineas) {
            lineas = new ArrayList<>(lineas.subList(0, maxLineas));
            lineas.set(maxLineas - 1, recortar(lineas.get(maxLineas - 1), ancho - 3) + "...");
        }
        return lineas;
    }

    private String recortar(String texto, int max) {
        return texto.length() <= max ? texto : texto.substring(0, max);
    }

    private String escapar(String texto) {
        return texto.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
