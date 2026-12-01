package com.vidanatural.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.vidanatural.extension.HookPostVenta;
import com.vidanatural.extension.HookPostVentaNoOp;
import com.vidanatural.model.DetalleVenta;
import com.vidanatural.model.EstadoVenta;
import com.vidanatural.model.MedioPago;
import com.vidanatural.model.Producto;
import com.vidanatural.model.Venta;

public class VentaDAO {

    private final HookPostVenta hookPostVenta;

    public VentaDAO() {
        this(new HookPostVentaNoOp());
    }

    public VentaDAO(HookPostVenta hookPostVenta) {
        this.hookPostVenta = (hookPostVenta != null) ? hookPostVenta : new HookPostVentaNoOp();
    }

    /**
     * Registra una nueva venta de forma atómica y concurrente:
     * 1) Consolida cantidades por código de producto y bloquea filas en orden determinístico (SELECT ... FOR UPDATE).
     * 2) Verifica estado activo y stock acumulado suficiente.
     * 3) Inserta venta y detalle_venta y descuenta stock dentro de una misma transacción (commit / rollback).
     * 4) Ejecuta el hook post-venta extensible (por defecto no-op en V1).
     */
    public boolean registrarVenta(Venta venta) throws Exception {
        if (venta == null || venta.getDetalles() == null || venta.getDetalles().isEmpty()) {
            throw new IllegalArgumentException("La venta debe contener al menos un detalle.");
        }

        // Consolidar cantidades por código de producto en orden alfabético para evitar deadlocks
        Map<String, Double> cantidadesPorCodigo = new TreeMap<>();
        for (DetalleVenta detalle : venta.getDetalles()) {
            if (detalle.getProductoCodigo() == null || detalle.getProductoCodigo().isBlank()) {
                throw new IllegalArgumentException("Todos los detalles deben tener un código de producto válido.");
            }
            if (Double.isNaN(detalle.getCantidad()) || Double.isInfinite(detalle.getCantidad()) || detalle.getCantidad() <= 0.0) {
                throw new IllegalArgumentException("La cantidad debe ser mayor a cero para el producto " + detalle.getProductoCodigo());
            }
            cantidadesPorCodigo.merge(detalle.getProductoCodigo(), detalle.getCantidad(), Double::sum);
        }

        String sqlVenta = "INSERT INTO venta (fecha, importe_total, medio_pago, estado, usuario_id, cliente_id) " +
                          "VALUES (?, ?, ?, ?, ?, ?)";
        String sqlDetalle = "INSERT INTO detalle_venta (venta_id, producto_codigo, cantidad, precio_unitario, subtotal) " +
                            "VALUES (?, ?, ?, ?, ?)";
        String sqlCheckStock = "SELECT descripcion, stock_actual, activo FROM producto WHERE codigo = ? FOR UPDATE";
        String sqlDescontarStock = "UPDATE producto SET stock_actual = ROUND(stock_actual - ?, 3) WHERE codigo = ?";

        Connection conn = null;
        try {
            conn = ConexionBD.getConexion();
            conn.setAutoCommit(false);

            // 1. BLOQUEAR FILAS EN ORDEN DETERMINÍSTICO Y VALIDAR STOCK ACUMULADO
            for (Map.Entry<String, Double> entry : cantidadesPorCodigo.entrySet()) {
                String codigoProd = entry.getKey();
                double cantidadRequerida = entry.getValue();

                try (PreparedStatement stmtCheck = conn.prepareStatement(sqlCheckStock)) {
                    stmtCheck.setString(1, codigoProd);
                    try (ResultSet rs = stmtCheck.executeQuery()) {
                        if (!rs.next()) {
                            throw new IllegalStateException("El producto con código " + codigoProd + " no existe.");
                        }
                        String descripcion = rs.getString("descripcion");
                        if (!rs.getBoolean("activo")) {
                            throw new IllegalStateException("El producto '" + descripcion + "' está dado de baja.");
                        }
                        double stockActual = rs.getDouble("stock_actual");
                        if (stockActual < cantidadRequerida) {
                            throw new IllegalStateException("Stock insuficiente para '" + descripcion +
                                    "'. Stock disponible: " + stockActual + ", solicitado: " + cantidadRequerida);
                        }
                    }
                }
            }

            // 2. INSERTAR CABECERA DE VENTA
            MedioPago medio = venta.getMedioPago() != null ? venta.getMedioPago() : MedioPago.EFECTIVO;
            venta.setMedioPago(medio);
            EstadoVenta estadoConfirmado = EstadoVenta.CONFIRMADA;
            venta.setEstado(estadoConfirmado);
            if (venta.getFecha() == null) {
                venta.setFecha(java.time.LocalDateTime.now());
            }

            try (PreparedStatement stmtVenta = conn.prepareStatement(sqlVenta, Statement.RETURN_GENERATED_KEYS)) {
                stmtVenta.setTimestamp(1, Timestamp.valueOf(venta.getFecha()));
                stmtVenta.setDouble(2, venta.getImporteTotal());
                stmtVenta.setString(3, medio.name());
                stmtVenta.setString(4, estadoConfirmado.name());
                stmtVenta.setInt(5, venta.getUsuarioId());
                if (venta.getClienteId() != null) {
                    stmtVenta.setInt(6, venta.getClienteId());
                } else {
                    stmtVenta.setNull(6, Types.INTEGER);
                }

                stmtVenta.executeUpdate();
                try (ResultSet rsKeys = stmtVenta.getGeneratedKeys()) {
                    if (rsKeys.next()) {
                        venta.setId(rsKeys.getInt(1));
                    }
                }
            }

            // 3. INSERTAR DETALLES Y DESCONTAR STOCK DE FORMA ATÓMICA
            try (PreparedStatement stmtDetalle = conn.prepareStatement(sqlDetalle);
                 PreparedStatement stmtStock = conn.prepareStatement(sqlDescontarStock)) {

                for (DetalleVenta d : venta.getDetalles()) {
                    stmtDetalle.setInt(1, venta.getId());
                    stmtDetalle.setString(2, d.getProductoCodigo());
                    stmtDetalle.setDouble(3, d.getCantidad());
                    stmtDetalle.setDouble(4, d.getPrecioUnitario());
                    stmtDetalle.setDouble(5, d.getSubtotal());
                    stmtDetalle.executeUpdate();
                }

                for (Map.Entry<String, Double> entry : cantidadesPorCodigo.entrySet()) {
                    stmtStock.setDouble(1, entry.getValue());
                    stmtStock.setString(2, entry.getKey());
                    int afectadas = stmtStock.executeUpdate();
                    if (afectadas == 0) {
                        throw new SQLException("No se pudo descontar stock para el producto " + entry.getKey());
                    }
                }
            }

            conn.commit();

            // 4. PUNTO DE EXTENSIÓN POST-VENTA (fuera del núcleo obligatorio de V1)
            hookPostVenta.ejecutar(venta);

            return true;

        } catch (Exception e) {
            if (conn != null) {
                try {
                    conn.rollback();
                } catch (SQLException ex) {
                    System.err.println("Error en rollback: " + ex.getMessage());
                }
            }
            throw e;
        } finally {
            if (conn != null) {
                try {
                    conn.setAutoCommit(true);
                    conn.close();
                } catch (SQLException e) {
                    System.err.println("Error al cerrar conexión: " + e.getMessage());
                }
            }
        }
    }

    public double calcularRecaudado(LocalDate desde, LocalDate hasta) {
        StringBuilder sql = new StringBuilder(
                "SELECT COALESCE(SUM(importe_total), 0) AS total FROM venta WHERE estado = 'CONFIRMADA' "
        );
        if (desde != null) sql.append("AND DATE(fecha) >= ? ");
        if (hasta != null) sql.append("AND DATE(fecha) <= ? ");

        try (Connection conn = ConexionBD.getConexion();
             PreparedStatement stmt = conn.prepareStatement(sql.toString())) {
            int paramIndex = 1;
            if (desde != null) stmt.setDate(paramIndex++, java.sql.Date.valueOf(desde));
            if (hasta != null) stmt.setDate(paramIndex++, java.sql.Date.valueOf(hasta));

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return Math.round(rs.getDouble("total") * 100.0) / 100.0;
                }
            }
        } catch (SQLException e) {
            System.err.println("Error al calcular recaudación: " + e.getMessage());
        }
        return 0.0;
    }

    public Map<String, Object> obtenerReporteRecaudacion(LocalDate desde, LocalDate hasta) {
        Map<String, Object> reporte = new HashMap<>();
        String filtroFecha = "";
        if (desde != null) filtroFecha += " AND DATE(v.fecha) >= ? ";
        if (hasta != null) filtroFecha += " AND DATE(v.fecha) <= ? ";

        String sqlTotales = "SELECT COUNT(*) AS cantidad, COALESCE(SUM(v.importe_total), 0) AS total " +
                            "FROM venta v WHERE v.estado = 'CONFIRMADA' " + filtroFecha;

        String sqlMedios = "SELECT v.medio_pago, COUNT(*) AS cantidad, COALESCE(SUM(v.importe_total), 0) AS total " +
                           "FROM venta v WHERE v.estado = 'CONFIRMADA' " + filtroFecha +
                           " GROUP BY v.medio_pago";

        String sqlTopProd = "SELECT d.producto_codigo, p.descripcion, COALESCE(SUM(d.cantidad), 0) AS unidades, COALESCE(SUM(d.subtotal), 0) AS recaudado " +
                            "FROM detalle_venta d " +
                            "JOIN venta v ON d.venta_id = v.id " +
                            "JOIN producto p ON d.producto_codigo = p.codigo " +
                            "WHERE v.estado = 'CONFIRMADA' " + filtroFecha +
                            " GROUP BY d.producto_codigo, p.descripcion ORDER BY recaudado DESC LIMIT 5";

        String sqlCategorias = "SELECT p.categoria, COALESCE(SUM(d.cantidad), 0) AS unidades, COALESCE(SUM(d.subtotal), 0) AS recaudado " +
                               "FROM detalle_venta d " +
                               "JOIN venta v ON d.venta_id = v.id " +
                               "JOIN producto p ON d.producto_codigo = p.codigo " +
                               "WHERE v.estado = 'CONFIRMADA' " + filtroFecha +
                               " GROUP BY p.categoria ORDER BY recaudado DESC";

        String sqlEvolucion = "SELECT DATE(v.fecha) AS dia, COUNT(*) AS cantidad, COALESCE(SUM(v.importe_total), 0) AS total " +
                              "FROM venta v WHERE v.estado = 'CONFIRMADA' " + filtroFecha +
                              " GROUP BY DATE(v.fecha) ORDER BY dia ASC";

        String sqlSinRotacion = "SELECT p.codigo, p.descripcion, p.categoria, p.stock_actual, p.precio_unitario " +
                                "FROM producto p " +
                                "WHERE p.activo = 1 AND p.codigo NOT IN (" +
                                "    SELECT DISTINCT d.producto_codigo " +
                                "    FROM detalle_venta d " +
                                "    JOIN venta v ON d.venta_id = v.id " +
                                "    WHERE v.estado = 'CONFIRMADA' " + filtroFecha +
                                ") ORDER BY p.stock_actual DESC, p.descripcion ASC";

        try (Connection conn = ConexionBD.getConexion()) {
            try (PreparedStatement stmt = conn.prepareStatement(sqlTotales)) {
                aplicarParametrosFecha(stmt, desde, hasta);
                try (ResultSet rs = stmt.executeQuery()) {
                    if (rs.next()) {
                        int cant = rs.getInt("cantidad");
                        double total = Math.round(rs.getDouble("total") * 100.0) / 100.0;
                        reporte.put("cantidadVentas", cant);
                        reporte.put("totalRecaudado", total);
                        reporte.put("ticketPromedio", cant > 0 ? Math.round((total / cant) * 100.0) / 100.0 : 0.0);
                    }
                }
            }

            List<Map<String, Object>> porMedioPago = new ArrayList<>();
            try (PreparedStatement stmt = conn.prepareStatement(sqlMedios)) {
                aplicarParametrosFecha(stmt, desde, hasta);
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        Map<String, Object> item = new HashMap<>();
                        item.put("medioPago", rs.getString("medio_pago"));
                        item.put("cantidad", rs.getInt("cantidad"));
                        item.put("total", Math.round(rs.getDouble("total") * 100.0) / 100.0);
                        porMedioPago.add(item);
                    }
                }
            }
            reporte.put("porMedioPago", porMedioPago);

            List<Map<String, Object>> topProductos = new ArrayList<>();
            try (PreparedStatement stmt = conn.prepareStatement(sqlTopProd)) {
                aplicarParametrosFecha(stmt, desde, hasta);
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        Map<String, Object> prod = new HashMap<>();
                        prod.put("codigo", rs.getString("producto_codigo"));
                        prod.put("descripcion", rs.getString("descripcion"));
                        prod.put("unidades", Math.round(rs.getDouble("unidades") * 1000.0) / 1000.0);
                        prod.put("recaudado", Math.round(rs.getDouble("recaudado") * 100.0) / 100.0);
                        topProductos.add(prod);
                    }
                }
            }
            reporte.put("topProductos", topProductos);

            List<Map<String, Object>> porCategoria = new ArrayList<>();
            try (PreparedStatement stmt = conn.prepareStatement(sqlCategorias)) {
                aplicarParametrosFecha(stmt, desde, hasta);
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        Map<String, Object> cat = new HashMap<>();
                        cat.put("categoria", rs.getString("categoria"));
                        cat.put("unidades", Math.round(rs.getDouble("unidades") * 1000.0) / 1000.0);
                        cat.put("recaudado", Math.round(rs.getDouble("recaudado") * 100.0) / 100.0);
                        porCategoria.add(cat);
                    }
                }
            }
            reporte.put("porCategoria", porCategoria);

            List<Map<String, Object>> evolucionDiaria = new ArrayList<>();
            try (PreparedStatement stmt = conn.prepareStatement(sqlEvolucion)) {
                aplicarParametrosFecha(stmt, desde, hasta);
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        Map<String, Object> dia = new HashMap<>();
                        dia.put("fecha", rs.getDate("dia").toString());
                        dia.put("cantidad", rs.getInt("cantidad"));
                        dia.put("total", Math.round(rs.getDouble("total") * 100.0) / 100.0);
                        evolucionDiaria.add(dia);
                    }
                }
            }
            reporte.put("evolucionDiaria", evolucionDiaria);

            List<Map<String, Object>> sinRotacion = new ArrayList<>();
            try (PreparedStatement stmt = conn.prepareStatement(sqlSinRotacion)) {
                aplicarParametrosFecha(stmt, desde, hasta);
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        Map<String, Object> prod = new HashMap<>();
                        prod.put("codigo", rs.getString("codigo"));
                        prod.put("descripcion", rs.getString("descripcion"));
                        prod.put("categoria", rs.getString("categoria"));
                        prod.put("stockActual", Math.round(rs.getDouble("stock_actual") * 1000.0) / 1000.0);
                        prod.put("precioUnitario", Math.round(rs.getDouble("precio_unitario") * 100.0) / 100.0);
                        sinRotacion.add(prod);
                    }
                }
            }
            reporte.put("sinRotacion", sinRotacion);

        } catch (SQLException e) {
            System.err.println("Error al generar reporte de recaudación: " + e.getMessage());
        }
        return reporte;
    }

    private void aplicarParametrosFecha(PreparedStatement stmt, LocalDate desde, LocalDate hasta) throws SQLException {
        int idx = 1;
        if (desde != null) stmt.setDate(idx++, java.sql.Date.valueOf(desde));
        if (hasta != null) stmt.setDate(idx++, java.sql.Date.valueOf(hasta));
    }

    public List<Venta> listarVentas() {
        List<Venta> lista = new ArrayList<>();
        String sqlVentas = "SELECT v.id, v.fecha, v.importe_total, v.medio_pago, " +
                           "v.estado, v.usuario_id, v.cliente_id " +
                           "FROM venta v ORDER BY v.fecha DESC";

        String sqlDetalles = "SELECT d.id, d.venta_id, d.producto_codigo, p.descripcion, " +
                             "d.cantidad, d.precio_unitario, d.subtotal " +
                             "FROM detalle_venta d " +
                             "JOIN producto p ON d.producto_codigo = p.codigo " +
                             "WHERE d.venta_id = ?";

        try (Connection conn = ConexionBD.getConexion();
             PreparedStatement stmtV = conn.prepareStatement(sqlVentas);
             ResultSet rsV = stmtV.executeQuery()) {

            while (rsV.next()) {
                Venta v = new Venta(
                        rsV.getInt("id"),
                        rsV.getTimestamp("fecha").toLocalDateTime(),
                        rsV.getDouble("importe_total"),
                        EstadoVenta.valueOf(rsV.getString("estado")),
                        rsV.getInt("usuario_id")
                );
                String mp = rsV.getString("medio_pago");
                if (mp != null) v.setMedioPago(MedioPago.valueOf(mp));

                int clienteId = rsV.getInt("cliente_id");
                if (!rsV.wasNull()) v.setClienteId(clienteId);

                try (PreparedStatement stmtD = conn.prepareStatement(sqlDetalles)) {
                    stmtD.setInt(1, v.getId());
                    try (ResultSet rsD = stmtD.executeQuery()) {
                        while (rsD.next()) {
                            DetalleVenta d = new DetalleVenta(
                                    rsD.getInt("id"),
                                    rsD.getInt("venta_id"),
                                    rsD.getString("producto_codigo"),
                                    rsD.getDouble("cantidad"),
                                    rsD.getDouble("subtotal")
                            );
                            d.setPrecioUnitario(rsD.getDouble("precio_unitario"));

                            Producto p = new Producto();
                            p.setCodigo(rsD.getString("producto_codigo"));
                            p.setDescripcion(rsD.getString("descripcion"));
                            p.setPrecioUnitario(rsD.getDouble("precio_unitario"));
                            d.setProducto(p);

                            v.getDetalles().add(d);
                        }
                    }
                }
                lista.add(v);
            }
        } catch (SQLException e) {
            System.err.println("Error al listar ventas: " + e.getMessage());
        }
        return lista;
    }
}
