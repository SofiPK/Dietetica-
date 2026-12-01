package com.vidanatural.service;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.vidanatural.dao.ProductoDAO;
import com.vidanatural.dao.VentaDAO;
import com.vidanatural.extension.PoliticaPrecio;
import com.vidanatural.extension.PoliticaPrecioEstandar;
import com.vidanatural.model.DetalleVenta;
import com.vidanatural.model.Producto;
import com.vidanatural.model.Venta;

public class GestorVentas {
    private final VentaDAO ventaDAO;
    private final ProductoDAO productoDAO;
    private final PoliticaPrecio politicaPrecio;
    private final ValidadorStock validadorStock;

    public GestorVentas() {
        this(new VentaDAO(), new ProductoDAO(), new PoliticaPrecioEstandar(), new ValidadorStock());
    }

    public GestorVentas(VentaDAO ventaDAO, ProductoDAO productoDAO,
                        PoliticaPrecio politicaPrecio, ValidadorStock validadorStock) {
        this.ventaDAO = (ventaDAO != null) ? ventaDAO : new VentaDAO();
        this.productoDAO = (productoDAO != null) ? productoDAO : new ProductoDAO();
        this.politicaPrecio = (politicaPrecio != null) ? politicaPrecio : new PoliticaPrecioEstandar();
        this.validadorStock = (validadorStock != null) ? validadorStock : new ValidadorStock();
    }

    public Map<String, Double> agruparPorProducto(List<DetalleVenta> detalles) {
        Map<String, Double> acumulado = new TreeMap<>();
        if (detalles == null) {
            return acumulado;
        }
        for (DetalleVenta d : detalles) {
            if (d != null && d.getProductoCodigo() != null && !d.getProductoCodigo().isBlank()) {
                validadorStock.validarCantidad(d.getCantidad());
                acumulado.merge(d.getProductoCodigo(), d.getCantidad(), Double::sum);
            }
        }
        return acumulado;
    }

    public boolean registrarVenta(Venta venta) throws Exception {
        if (venta == null || venta.getDetalles() == null || venta.getDetalles().isEmpty()) {
            throw new IllegalArgumentException("La venta debe contener al menos un producto.");
        }

        // Agrupar cantidades totales por producto para validar stock acumulado antes de persistir
        Map<String, Double> cantidadesTotales = agruparPorProducto(venta.getDetalles());
        Map<String, Producto> productosCache = new HashMap<>();

        for (Map.Entry<String, Double> entry : cantidadesTotales.entrySet()) {
            String codigo = entry.getKey();
            double cantidadTotal = entry.getValue();

            Producto prod = productoDAO.buscarPorCodigo(codigo);
            if (prod == null) {
                throw new IllegalStateException("El producto " + codigo + " no existe.");
            }
            validadorStock.validarStockDisponible(prod, cantidadTotal);
            productosCache.put(codigo, prod);
        }

        for (DetalleVenta d : venta.getDetalles()) {
            Producto prod = productosCache.get(d.getProductoCodigo());
            double precioCalculado = politicaPrecio.calcularPrecioUnitario(prod, d.getCantidad());
            validadorStock.validarPrecio(precioCalculado);

            d.setProducto(prod);
            d.calcularSubtotal(precioCalculado);
        }

        venta.calcularTotal();
        return ventaDAO.registrarVenta(venta);
    }

    public double calcularRecaudado(LocalDate desde, LocalDate hasta) {
        return ventaDAO.calcularRecaudado(desde, hasta);
    }

    public Map<String, Object> obtenerReporteRecaudacion(LocalDate desde, LocalDate hasta) {
        return ventaDAO.obtenerReporteRecaudacion(desde, hasta);
    }

    public List<Venta> listarVentas() {
        return ventaDAO.listarVentas();
    }
}
