package com.vidanatural.service;

import java.util.ArrayList;
import java.util.List;

import com.vidanatural.dao.ProductoDAO;
import com.vidanatural.model.Producto;

public class GestorProductos {
    private final ProductoDAO productoDAO;
    private final ValidadorStock validadorStock;

    public GestorProductos() {
        this(new ProductoDAO(), new ValidadorStock());
    }

    public GestorProductos(ProductoDAO productoDAO, ValidadorStock validadorStock) {
        this.productoDAO = (productoDAO != null) ? productoDAO : new ProductoDAO();
        this.validadorStock = (validadorStock != null) ? validadorStock : new ValidadorStock();
    }

    public boolean registrarProducto(Producto p) {
        if (p == null || p.getCodigo() == null || p.getCodigo().trim().isEmpty()) {
            return false;
        }
        validadorStock.validarPrecio(p.getPrecioUnitario());
        if (p.getStockActual() < 0.0 || p.getStockMinimo() < 0.0) {
            throw new IllegalArgumentException("El stock actual y el stock mínimo no pueden ser negativos");
        }
        p.setCodigo(p.getCodigo().trim().toUpperCase());
        return productoDAO.registrar(p);
    }

    public Producto buscarPorCodigo(String codigo) {
        if (codigo == null || codigo.trim().isEmpty()) {
            return null;
        }
        return productoDAO.buscarPorCodigo(codigo.trim().toUpperCase());
    }

    public List<Producto> listarTodos() {
        return productoDAO.listarTodos();
    }

    /**
     * Productos activos por debajo del límite mínimo permitido (para GERENTE / ADMIN).
     */
    public List<Producto> listarStockBajo() {
        return productoDAO.listarBajoStockMinimo();
    }

    /**
     * Productos activos en estado crítico (stock en 0 o por debajo del stock mínimo) para EMPLEADO / ADMIN.
     */
    public List<Producto> listarStockCritico() {
        List<Producto> base = productoDAO.listarBajoStockMinimo();
        List<Producto> criticos = new ArrayList<>();
        if (base == null) {
            return criticos;
        }
        for (Producto p : base) {
            if (p != null && p.isActivo() && (p.getStockActual() <= 0.0 || p.getStockActual() < p.getStockMinimo())) {
                criticos.add(p);
            }
        }
        return criticos;
    }

    public boolean modificarProducto(Producto p) {
        if (p == null || p.getCodigo() == null || p.getCodigo().trim().isEmpty()) {
            return false;
        }
        validadorStock.validarPrecio(p.getPrecioUnitario());
        if (p.getStockActual() < 0.0 || p.getStockMinimo() < 0.0) {
            throw new IllegalArgumentException("El stock actual y el stock mínimo no pueden ser negativos");
        }
        p.setCodigo(p.getCodigo().trim().toUpperCase());
        return productoDAO.modificar(p);
    }

    public boolean darDeBaja(String codigo) {
        if (codigo == null || codigo.trim().isEmpty()) {
            return false;
        }
        return productoDAO.darDeBaja(codigo.trim().toUpperCase());
    }
}
