package com.vidanatural.server;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import com.vidanatural.model.Categoria;
import com.vidanatural.model.Cliente;
import com.vidanatural.model.DetalleVenta;
import com.vidanatural.model.MedioPago;
import com.vidanatural.model.Producto;
import com.vidanatural.model.Usuario;
import com.vidanatural.model.Venta;
import com.vidanatural.security.FiltroAutorizacion;
import com.vidanatural.security.FiltroAutorizacion.SeguridadException;
import com.vidanatural.security.Rol;
import com.vidanatural.service.GestorClientes;
import com.vidanatural.service.GestorProductos;
import com.vidanatural.service.GestorUsuarios;
import com.vidanatural.service.GestorVentas;
import com.vidanatural.service.SistemaLogin;

/**
 * Servidor Web embebido en Java puro usando com.sun.net.httpserver.
 * Valida sesión e identidad del lado del servidor y aplica RBAC por Rol (ADMIN, GERENTE, EMPLEADO).
 */
public class ServidorWeb {

    private static final int PUERTO = 8080;
    private static final String CARPETA_WEB = "web";
    private static final String COOKIE_SESION = "VN_SESSION_ID";

    private final GestorProductos gestorProductos = new GestorProductos();
    private final GestorVentas gestorVentas = new GestorVentas();
    private final GestorClientes gestorClientes = new GestorClientes();
    private final GestorUsuarios gestorUsuarios = new GestorUsuarios();
    private final SistemaLogin sistemaLogin = new SistemaLogin();
    private final FiltroAutorizacion filtroAutorizacion = new FiltroAutorizacion();

    public void iniciar() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(PUERTO), 0);

        // 1. Autenticación y usuarios
        server.createContext("/api/login", new LoginHandler());
        server.createContext("/api/logout", new LogoutHandler());
        server.createContext("/api/usuarios", new UsuariosHandler());
        server.createContext("/api/usuarios/cambiar-password", new CambiarPasswordHandler());

        // 2. Productos, stock y stock crítico
        server.createContext("/api/productos", new ProductosHandler());
        server.createContext("/api/productos/buscar", new BuscarProductoHandler());
        server.createContext("/api/productos/stock-bajo", new StockBajoHandler());
        server.createContext("/api/productos/stock-critico", new StockCriticoHandler());

        // 3. Ventas, historial y reporte de ventas realizadas
        server.createContext("/api/ventas", new VentasHandler());
        server.createContext("/api/ventas/recaudado", new RecaudadoHandler());

        // 4. Clientes (núcleo activo)
        server.createContext("/api/clientes", new ClientesHandler());
        server.createContext("/api/clientes/buscar", new BuscarClienteHandler());

        // 5. Archivos estáticos del frontend (HTML, CSS, JS)
        server.createContext("/", new ArchivosEstaticosHandler());

        server.setExecutor(null);
        server.start();

        System.out.println("=================================================");
        System.out.println("DIETÉTICA VIDA NATURAL — SERVIDOR INICIADO");
        System.out.println("Abrí tu navegador en: http://localhost:" + PUERTO);
        System.out.println("=================================================");
    }

    // ============================================================
    // HANDLERS DE AUTENTICACIÓN Y USUARIOS
    // ============================================================

    private class LoginHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                responderJson(exchange, 405, "{\"error\":\"Método no permitido\"}");
                return;
            }
            String body = leerCuerpo(exchange);
            Map<String, String> json = parseSimpleJson(body);
            String usuario = json.get("nombreUsuario");
            String clave = json.get("contrasena");

            try {
                Usuario u = sistemaLogin.autenticar(usuario, clave);
                if (u != null && u.isActivo() && u.getRol() != null) {
                    String tokenSesion = UUID.randomUUID().toString();
                    filtroAutorizacion.registrarSesion(tokenSesion, u);
                    exchange.getResponseHeaders().add(
                        "Set-Cookie",
                        COOKIE_SESION + "=" + tokenSesion + "; HttpOnly; Path=/; SameSite=Strict"
                    );
                    String resp = String.format(
                        "{\"id\":%d,\"nombreUsuario\":\"%s\",\"nombre\":\"%s\",\"apellido\":\"%s\",\"rol\":\"%s\",\"activo\":%b}",
                        u.getId(), escaparJson(u.getNombreUsuario()), escaparJson(u.getNombre()),
                        escaparJson(u.getApellido()), u.getRol().name(), u.isActivo()
                    );
                    responderJson(exchange, 200, resp);
                } else {
                    responderJson(exchange, 401, "{\"error\":\"Usuario o contraseña incorrectos, o cuenta desactivada\"}");
                }
            } catch (Exception e) {
                responderJson(exchange, 500, "{\"error\":\"Error de base de datos MySQL: " + escaparJson(e.getMessage()) + "\"}");
            }
        }
    }

    private class LogoutHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                responderJson(exchange, 405, "{\"error\":\"Método no permitido\"}");
                return;
            }
            String token = extraerTokenSesion(exchange);
            filtroAutorizacion.cerrarSesion(token);
            exchange.getResponseHeaders().add(
                "Set-Cookie",
                COOKIE_SESION + "=; HttpOnly; Path=/; Max-Age=0; SameSite=Strict"
            );
            responderJson(exchange, 200, "{\"exito\":true}");
        }
    }

    private class UsuariosHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            Usuario operador = autorizar(exchange, Rol.ADMIN);
            if (operador == null) return;

            String metodo = exchange.getRequestMethod().toUpperCase();
            try {
                switch (metodo) {
                    case "GET":
                        List<Usuario> lista = gestorUsuarios.listarTodos();
                        StringBuilder sb = new StringBuilder("[");
                        for (int i = 0; i < lista.size(); i++) {
                            sb.append(usuarioAJson(lista.get(i)));
                            if (i < lista.size() - 1) sb.append(",");
                        }
                        sb.append("]");
                        responderJson(exchange, 200, sb.toString());
                        break;

                    case "POST":
                        Usuario nuevo = jsonAUsuario(leerCuerpo(exchange));
                        Usuario creado = gestorUsuarios.crearUsuario(nuevo);
                        responderJson(exchange, 200, "{\"exito\":true,\"usuario\":" + usuarioAJson(creado) + "}");
                        break;

                    case "PUT":
                        Usuario editado = jsonAUsuario(leerCuerpo(exchange));
                        gestorUsuarios.actualizarUsuario(editado, operador.getId());
                        responderJson(exchange, 200, "{\"exito\":true}");
                        break;

                    case "DELETE":
                        Map<String, String> qDel = parseQuery(exchange.getRequestURI().getQuery());
                        int idObjetivo = Integer.parseInt(qDel.get("id"));
                        boolean activar = "true".equalsIgnoreCase(qDel.get("activar"));
                        gestorUsuarios.cambiarEstadoUsuario(idObjetivo, activar, operador.getId());
                        responderJson(exchange, 200, "{\"exito\":true}");
                        break;

                    default:
                        responderJson(exchange, 405, "{\"error\":\"Método no permitido\"}");
                }
            } catch (IllegalArgumentException e) {
                responderJson(exchange, 400, "{\"error\":\"" + escaparJson(e.getMessage()) + "\"}");
            } catch (Exception e) {
                responderJson(exchange, 500, "{\"error\":\"Error al procesar usuario: " + escaparJson(e.getMessage()) + "\"}");
            }
        }
    }

    private class CambiarPasswordHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            Usuario usuarioActual = autorizar(exchange, Rol.ADMIN, Rol.GERENTE, Rol.EMPLEADO);
            if (usuarioActual == null) return;

            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                responderJson(exchange, 405, "{\"error\":\"Método no permitido\"}");
                return;
            }

            try {
                Map<String, String> body = parseSimpleJson(leerCuerpo(exchange));
                String actual = body.get("contrasenaActual");
                String nueva = body.get("contrasenaNueva");
                gestorUsuarios.cambiarContrasenaPropia(usuarioActual.getId(), actual, nueva);
                responderJson(exchange, 200, "{\"exito\":true,\"mensaje\":\"Contraseña actualizada correctamente\"}");
            } catch (IllegalArgumentException e) {
                responderJson(exchange, 400, "{\"error\":\"" + escaparJson(e.getMessage()) + "\"}");
            } catch (Exception e) {
                responderJson(exchange, 500, "{\"error\":\"Error al actualizar contraseña: " + escaparJson(e.getMessage()) + "\"}");
            }
        }
    }

    // ============================================================
    // HANDLERS DE PRODUCTOS Y STOCK
    // ============================================================

    private class BuscarProductoHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (autorizar(exchange, Rol.ADMIN, Rol.EMPLEADO) == null) return;

            Map<String, String> query = parseQuery(exchange.getRequestURI().getQuery());
            String codigo = query.get("codigo");
            Producto p = gestorProductos.buscarPorCodigo(codigo);
            if (p != null) {
                responderJson(exchange, 200, productoAJson(p));
            } else {
                responderJson(exchange, 404, "{\"error\":\"Producto no encontrado\"}");
            }
        }
    }

    private class ProductosHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String metodo = exchange.getRequestMethod().toUpperCase();
            if ("GET".equals(metodo)) {
                // ADMIN y EMPLEADO pueden consultar stock; GERENTE consulta productos bajo stock mínimo en su endpoint específico
                if (autorizar(exchange, Rol.ADMIN, Rol.EMPLEADO) == null) return;
                responderJson(exchange, 200, productosAJson(gestorProductos.listarTodos()));
                return;
            }

            // Crear, editar o dar de baja productos: exclusivo ADMIN
            if (autorizar(exchange, Rol.ADMIN) == null) return;

            switch (metodo) {
                case "POST":
                    try {
                        Producto nuevo = jsonAProducto(leerCuerpo(exchange));
                        boolean ok = gestorProductos.registrarProducto(nuevo);
                        responderJson(exchange, ok ? 200 : 400, "{\"exito\":" + ok + "}");
                    } catch (Exception e) {
                        responderJson(exchange, 400, "{\"error\":\"" + escaparJson(e.getMessage()) + "\"}");
                    }
                    break;

                case "PUT":
                    try {
                        Producto editado = jsonAProducto(leerCuerpo(exchange));
                        boolean ok = gestorProductos.modificarProducto(editado);
                        responderJson(exchange, ok ? 200 : 400, "{\"exito\":" + ok + "}");
                    } catch (Exception e) {
                        responderJson(exchange, 400, "{\"error\":\"" + escaparJson(e.getMessage()) + "\"}");
                    }
                    break;

                case "DELETE":
                    Map<String, String> query = parseQuery(exchange.getRequestURI().getQuery());
                    String codigo = query.get("codigo");
                    boolean bajaOk = gestorProductos.darDeBaja(codigo);
                    responderJson(exchange, bajaOk ? 200 : 400, "{\"exito\":" + bajaOk + "}");
                    break;

                default:
                    responderJson(exchange, 405, "{\"error\":\"Método no permitido\"}");
            }
        }
    }

    private class StockBajoHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            // GERENTE (y ADMIN) consultan productos debajo del límite permitido en stock
            if (autorizar(exchange, Rol.ADMIN, Rol.GERENTE) == null) return;
            responderJson(exchange, 200, productosAJson(gestorProductos.listarStockBajo()));
        }
    }

    private class StockCriticoHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            // EMPLEADO (y ADMIN) consultan stock crítico
            if (autorizar(exchange, Rol.ADMIN, Rol.EMPLEADO) == null) return;
            responderJson(exchange, 200, productosAJson(gestorProductos.listarStockCritico()));
        }
    }

    // ============================================================
    // HANDLERS DE VENTAS E HISTORIAL / REPORTE DE VENTAS
    // ============================================================

    private class VentasHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String metodo = exchange.getRequestMethod().toUpperCase();

            if ("GET".equals(metodo)) {
                // Historial de ventas: EMPLEADO y ADMIN
                if (autorizar(exchange, Rol.ADMIN, Rol.EMPLEADO) == null) return;

                List<Venta> ventas = gestorVentas.listarVentas();
                StringBuilder sb = new StringBuilder("[");
                for (int i = 0; i < ventas.size(); i++) {
                    sb.append(ventaAJson(ventas.get(i)));
                    if (i < ventas.size() - 1) sb.append(",");
                }
                sb.append("]");
                responderJson(exchange, 200, sb.toString());
                return;
            }

            if ("POST".equals(metodo)) {
                // Registrar venta: EMPLEADO y ADMIN; usuarioId siempre tomado de la sesión autenticada en servidor
                Usuario usuarioAutenticado = autorizar(exchange, Rol.ADMIN, Rol.EMPLEADO);
                if (usuarioAutenticado == null) return;

                try {
                    String body = leerCuerpo(exchange);
                    Venta venta = parseVentaJson(body);
                    venta.setUsuarioId(usuarioAutenticado.getId());
                    boolean exito = gestorVentas.registrarVenta(venta);
                    responderJson(exchange, 200, String.format(Locale.US,
                        "{\"exito\":%b,\"ventaId\":%d,\"importeTotal\":%.2f}",
                        exito, venta.getId(), venta.getImporteTotal()
                    ));
                } catch (Exception e) {
                    responderJson(exchange, 400, "{\"exito\":false,\"error\":\"" + escaparJson(e.getMessage()) + "\"}");
                }
                return;
            }

            responderJson(exchange, 405, "{\"error\":\"Método no permitido\"}");
        }
    }

    private class RecaudadoHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            // Ver cuánto se vendió: GERENTE y ADMIN
            if (autorizar(exchange, Rol.ADMIN, Rol.GERENTE) == null) return;

            try {
                Map<String, String> query = parseQuery(exchange.getRequestURI().getQuery());
                String desdeStr = query.get("desde");
                String hastaStr = query.get("hasta");

                LocalDate desde = (desdeStr != null && !desdeStr.isEmpty()) ? LocalDate.parse(desdeStr) : null;
                LocalDate hasta = (hastaStr != null && !hastaStr.isEmpty()) ? LocalDate.parse(hastaStr) : null;

                Map<String, Object> rep = gestorVentas.obtenerReporteRecaudacion(desde, hasta);
                double total = rep.containsKey("totalRecaudado") ? ((Number) rep.get("totalRecaudado")).doubleValue() : 0.0;
                int cantidad = rep.containsKey("cantidadVentas") ? ((Number) rep.get("cantidadVentas")).intValue() : 0;
                double ticketProm = rep.containsKey("ticketPromedio") ? ((Number) rep.get("ticketPromedio")).doubleValue() : 0.0;

                StringBuilder json = new StringBuilder();
                json.append(String.format(Locale.US,
                    "{\"recaudado\":%.2f,\"totalRecaudado\":%.2f,\"cantidadVentas\":%d,\"ticketPromedio\":%.2f,",
                    total, total, cantidad, ticketProm
                ));

                json.append("\"porMedioPago\":[");
                List<Map<String, Object>> medios = obtenerLista(rep, "porMedioPago");
                for (int i = 0; i < medios.size(); i++) {
                    Map<String, Object> m = medios.get(i);
                    json.append(String.format(Locale.US,
                        "{\"medioPago\":\"%s\",\"cantidad\":%d,\"total\":%.2f}",
                        escaparJson(String.valueOf(m.get("medioPago"))),
                        ((Number) m.get("cantidad")).intValue(),
                        ((Number) m.get("total")).doubleValue()
                    ));
                    if (i < medios.size() - 1) json.append(",");
                }
                json.append("],");

                json.append("\"topProductos\":[");
                List<Map<String, Object>> tops = obtenerLista(rep, "topProductos");
                for (int i = 0; i < tops.size(); i++) {
                    Map<String, Object> t = tops.get(i);
                    json.append(String.format(Locale.US,
                        "{\"codigo\":\"%s\",\"descripcion\":\"%s\",\"unidades\":%.3f,\"recaudado\":%.2f}",
                        escaparJson((String) t.get("codigo")),
                        escaparJson((String) t.get("descripcion")),
                        ((Number) t.get("unidades")).doubleValue(),
                        ((Number) t.get("recaudado")).doubleValue()
                    ));
                    if (i < tops.size() - 1) json.append(",");
                }
                json.append("]}");

                responderJson(exchange, 200, json.toString());
            } catch (Exception e) {
                responderJson(exchange, 400, "{\"error\":\"" + escaparJson(e.getMessage()) + "\"}");
            }
        }
    }

    // ============================================================
    // HANDLERS DE CLIENTES
    // ============================================================

    private class BuscarClienteHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (autorizar(exchange, Rol.ADMIN, Rol.EMPLEADO) == null) return;

            Map<String, String> query = parseQuery(exchange.getRequestURI().getQuery());
            String q = query.getOrDefault("q", "");
            List<Cliente> lista = gestorClientes.buscar(q);
            responderJson(exchange, 200, clientesAJson(lista));
        }
    }

    private class ClientesHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (autorizar(exchange, Rol.ADMIN) == null) return;

            String metodo = exchange.getRequestMethod().toUpperCase();
            switch (metodo) {
                case "GET":
                    Map<String, String> query = parseQuery(exchange.getRequestURI().getQuery());
                    boolean soloActivos = "true".equalsIgnoreCase(query.get("soloActivos"));
                    responderJson(exchange, 200, clientesAJson(gestorClientes.listar(soloActivos)));
                    break;

                case "POST":
                    try {
                        Cliente nuevo = jsonACliente(leerCuerpo(exchange));
                        gestorClientes.registrar(nuevo);
                        responderJson(exchange, 200, "{\"exito\":true,\"cliente\":" + clienteAJson(nuevo) + "}");
                    } catch (Exception e) {
                        responderJson(exchange, 400, "{\"error\":\"" + escaparJson(e.getMessage()) + "\"}");
                    }
                    break;

                case "PUT":
                    try {
                        Cliente editado = jsonACliente(leerCuerpo(exchange));
                        boolean ok = gestorClientes.actualizar(editado);
                        responderJson(exchange, ok ? 200 : 400, "{\"exito\":" + ok + "}");
                    } catch (Exception e) {
                        responderJson(exchange, 400, "{\"error\":\"" + escaparJson(e.getMessage()) + "\"}");
                    }
                    break;

                case "DELETE":
                    try {
                        Map<String, String> qDel = parseQuery(exchange.getRequestURI().getQuery());
                        int id = Integer.parseInt(qDel.get("id"));
                        boolean ok = gestorClientes.cambiarEstado(id, false);
                        responderJson(exchange, ok ? 200 : 400, "{\"exito\":" + ok + "}");
                    } catch (Exception e) {
                        responderJson(exchange, 400, "{\"error\":\"" + escaparJson(e.getMessage()) + "\"}");
                    }
                    break;

                default:
                    responderJson(exchange, 405, "{\"error\":\"Método no permitido\"}");
            }
        }
    }

    // ============================================================
    // ARCHIVOS ESTÁTICOS
    // ============================================================

    private class ArchivosEstaticosHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String path = exchange.getRequestURI().getPath();
            if ("/".equals(path)) path = "/index.html";

            Path archivo = Paths.get(CARPETA_WEB, path.substring(1));
            if (!Files.exists(archivo) || Files.isDirectory(archivo)) {
                byte[] resp = "404 - Archivo no encontrado".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(404, resp.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(resp);
                }
                return;
            }

            String contentType = "text/plain";
            if (path.endsWith(".html")) contentType = "text/html; charset=UTF-8";
            else if (path.endsWith(".css")) contentType = "text/css; charset=UTF-8";
            else if (path.endsWith(".js")) contentType = "application/javascript; charset=UTF-8";
            else if (path.endsWith(".jfif") || path.endsWith(".jpg") || path.endsWith(".jpeg")) contentType = "image/jpeg";
            else if (path.endsWith(".png")) contentType = "image/png";

            byte[] bytes = Files.readAllBytes(archivo);
            exchange.getResponseHeaders().set("Content-Type", contentType);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        }
    }

    // ============================================================
    // UTILIDADES DE SEGURIDAD, SERIALIZACIÓN Y PARSEO JSON
    // ============================================================

    private Usuario autorizar(HttpExchange exchange, Rol... rolesPermitidos) throws IOException {
        try {
            String token = extraerTokenSesion(exchange);
            Usuario usuario = filtroAutorizacion.resolverSesion(token);
            filtroAutorizacion.exigirRoles(usuario, rolesPermitidos);
            return usuario;
        } catch (SeguridadException ex) {
            responderJson(exchange, ex.getCodigoHttp(), "{\"error\":\"" + escaparJson(ex.getMessage()) + "\"}");
            return null;
        }
    }

    private String extraerTokenSesion(HttpExchange exchange) {
        String cookieHeader = exchange.getRequestHeaders().getFirst("Cookie");
        if (cookieHeader != null && !cookieHeader.isBlank()) {
            for (String parte : cookieHeader.split(";")) {
                String[] kv = parte.trim().split("=", 2);
                if (kv.length == 2 && COOKIE_SESION.equals(kv[0].trim())) {
                    return kv[1].trim();
                }
            }
        }
        String authHeader = exchange.getRequestHeaders().getFirst("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            return authHeader.substring(7).trim();
        }
        return null;
    }

    private void responderJson(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private String leerCuerpo(HttpExchange exchange) throws IOException {
        try (InputStream is = exchange.getRequestBody();
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[1024];
            int leidos;
            while ((leidos = is.read(buffer)) != -1) {
                bos.write(buffer, 0, leidos);
            }
            return bos.toString(StandardCharsets.UTF_8);
        }
    }

    /**
     * Extrae de forma segura una lista de mapas del reporte de recaudación.
     * Centraliza el cast genérico para no repetir @SuppressWarnings en cada handler.
     */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> obtenerLista(Map<String, Object> reporte, String clave) {
        Object valor = reporte.get(clave);
        if (valor instanceof List) {
            return (List<Map<String, Object>>) valor;
        }
        return new ArrayList<>();
    }

    private String productosAJson(List<Producto> lista) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < lista.size(); i++) {
            sb.append(productoAJson(lista.get(i)));
            if (i < lista.size() - 1) sb.append(",");
        }
        sb.append("]");
        return sb.toString();
    }

    private String usuarioAJson(Usuario u) {
        return String.format(Locale.US,
            "{\"id\":%d,\"nombreUsuario\":\"%s\",\"nombre\":\"%s\",\"apellido\":\"%s\",\"rol\":\"%s\",\"activo\":%b}",
            u.getId(), escaparJson(u.getNombreUsuario()), escaparJson(u.getNombre()),
            escaparJson(u.getApellido()), u.getRol() != null ? u.getRol().name() : "", u.isActivo()
        );
    }

    private Usuario jsonAUsuario(String json) {
        Map<String, String> m = parseSimpleJson(json);
        Usuario u = new Usuario();
        if (m.containsKey("id") && !m.get("id").isEmpty() && !"null".equalsIgnoreCase(m.get("id"))) {
            u.setId(Integer.parseInt(m.get("id")));
        }
        u.setNombreUsuario(m.get("nombreUsuario"));
        u.setNombre(m.get("nombre"));
        u.setApellido(m.get("apellido"));
        u.setContrasena(m.get("contrasena"));
        if (m.containsKey("rol") && !m.get("rol").isEmpty()) {
            u.setRol(Rol.valueOf(m.get("rol").toUpperCase()));
        }
        u.setActivo(!"false".equalsIgnoreCase(m.get("activo")));
        return u;
    }

    private String productoAJson(Producto p) {
        return String.format(Locale.US,
            "{\"codigo\":\"%s\",\"descripcion\":\"%s\",\"categoria\":\"%s\",\"precioUnitario\":%.2f,\"stockActual\":%.3f,\"stockMinimo\":%.3f,\"activo\":%b}",
            escaparJson(p.getCodigo()), escaparJson(p.getDescripcion()), p.getCategoria().name(),
            p.getPrecioUnitario(), p.getStockActual(), p.getStockMinimo(), p.isActivo()
        );
    }

    private String clienteAJson(Cliente c) {
        return String.format(Locale.US,
            "{\"id\":%d,\"dniCuit\":\"%s\",\"nombre\":\"%s\",\"apellido\":\"%s\",\"telefono\":\"%s\",\"email\":\"%s\",\"activo\":%b}",
            c.getId(), escaparJson(c.getDniCuit()), escaparJson(c.getNombre()), escaparJson(c.getApellido()),
            escaparJson(c.getTelefono()), escaparJson(c.getEmail()), c.isActivo()
        );
    }

    private String clientesAJson(List<Cliente> lista) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < lista.size(); i++) {
            sb.append(clienteAJson(lista.get(i)));
            if (i < lista.size() - 1) sb.append(",");
        }
        sb.append("]");
        return sb.toString();
    }

    private String ventaAJson(Venta v) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.US,
            "{\"id\":%d,\"fecha\":\"%s\",\"importeTotal\":%.2f,\"medioPago\":\"%s\",\"estado\":\"%s\",\"usuarioId\":%d,\"clienteId\":%s,\"detalles\":[",
            v.getId(),
            v.getFecha().toString(),
            v.getImporteTotal(),
            v.getMedioPago() != null ? v.getMedioPago().name() : "EFECTIVO",
            v.getEstado().name(),
            v.getUsuarioId(),
            v.getClienteId() != null ? v.getClienteId().toString() : "null"
        ));
        for (int i = 0; i < v.getDetalles().size(); i++) {
            DetalleVenta d = v.getDetalles().get(i);
            String desc = (d.getProducto() != null) ? d.getProducto().getDescripcion() : "";
            double precioU = d.getPrecioUnitario() > 0 ? d.getPrecioUnitario()
                    : ((d.getProducto() != null) ? d.getProducto().getPrecioUnitario() : 0.0);
            sb.append(String.format(Locale.US,
                "{\"id\":%d,\"productoCodigo\":\"%s\",\"descripcion\":\"%s\",\"cantidad\":%.3f,\"precioUnitario\":%.2f,\"subtotal\":%.2f}",
                d.getId(), escaparJson(d.getProductoCodigo()), escaparJson(desc),
                d.getCantidad(), precioU, d.getSubtotal()
            ));
            if (i < v.getDetalles().size() - 1) sb.append(",");
        }
        sb.append("]}");
        return sb.toString();
    }

    private Producto jsonAProducto(String json) {
        Map<String, String> m = parseSimpleJson(json);
        Producto p = new Producto();
        p.setCodigo(m.get("codigo"));
        p.setDescripcion(m.get("descripcion"));
        p.setCategoria(Categoria.valueOf(m.get("categoria")));
        p.setPrecioUnitario(Double.parseDouble(m.get("precioUnitario")));
        p.setStockActual(Double.parseDouble(m.get("stockActual")));
        p.setStockMinimo(Double.parseDouble(m.get("stockMinimo")));
        p.setActivo(!"false".equalsIgnoreCase(m.get("activo")));
        return p;
    }

    private Cliente jsonACliente(String json) {
        Map<String, String> m = parseSimpleJson(json);
        Cliente c = new Cliente();
        if (m.containsKey("id") && !m.get("id").isEmpty() && !"null".equalsIgnoreCase(m.get("id"))) {
            c.setId(Integer.parseInt(m.get("id")));
        }
        c.setDniCuit(m.get("dniCuit"));
        c.setNombre(m.get("nombre"));
        c.setApellido(m.get("apellido"));
        c.setTelefono(m.get("telefono"));
        c.setEmail(m.get("email"));
        c.setActivo(!"false".equalsIgnoreCase(m.get("activo")));
        return c;
    }

    private Venta parseVentaJson(String json) {
        Venta v = new Venta();
        Map<String, String> cabecera = parseSimpleJson(json);

        if (cabecera.containsKey("clienteId")) {
            String cid = cabecera.get("clienteId").replaceAll("[^0-9]", "");
            if (!cid.isEmpty()) v.setClienteId(Integer.parseInt(cid));
        }
        if (cabecera.containsKey("medioPago")) {
            String mp = cabecera.get("medioPago").trim().toUpperCase();
            if (!mp.isEmpty() && !"NULL".equals(mp)) {
                v.setMedioPago(MedioPago.valueOf(mp));
            }
        }

        int detIdx = json.indexOf("\"detalles\"");
        if (detIdx != -1) {
            int startArr = json.indexOf("[", detIdx);
            int endArr = json.indexOf("]", startArr);
            if (startArr != -1 && endArr != -1) {
                String arrayContent = json.substring(startArr + 1, endArr);
                String[] items = arrayContent.split("\\},\\{");
                for (String item : items) {
                    item = item.replace("{", "").replace("}", "");
                    Map<String, String> m = parseSimpleJson("{" + item + "}");
                    String codigo = m.get("productoCodigo");
                    double cant = Double.parseDouble(m.get("cantidad"));
                    double subtotal = m.containsKey("subtotal") ? Double.parseDouble(m.get("subtotal")) : 0.0;
                    v.agregarDetalle(new DetalleVenta(0, 0, codigo, cant, subtotal));
                }
            }
        }
        return v;
    }

    private Map<String, String> parseSimpleJson(String json) {
        Map<String, String> mapa = new HashMap<>();
        String limpio = json.trim().replaceAll("[{}\"]", "");
        String[] pares = limpio.split(",");
        for (String par : pares) {
            String[] kv = par.split(":", 2);
            if (kv.length == 2) {
                mapa.put(kv[0].trim(), kv[1].trim());
            }
        }
        return mapa;
    }

    private Map<String, String> parseQuery(String query) {
        Map<String, String> result = new HashMap<>();
        if (query == null) return result;
        for (String param : query.split("&")) {
            String[] entry = param.split("=");
            if (entry.length > 1) {
                result.put(URLDecoder.decode(entry[0], StandardCharsets.UTF_8),
                           URLDecoder.decode(entry[1], StandardCharsets.UTF_8));
            }
        }
        return result;
    }

    private String escaparJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", "");
    }
}
