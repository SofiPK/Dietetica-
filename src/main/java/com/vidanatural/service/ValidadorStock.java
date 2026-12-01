package com.vidanatural.service;

import com.vidanatural.model.Producto;

public class ValidadorStock {

    public void validarCantidad(double cantidad) {
        if (Double.isNaN(cantidad) || Double.isInfinite(cantidad) || cantidad <= 0.0) {
            throw new IllegalArgumentException("La cantidad debe ser mayor a cero");
        }
    }

    public void validarPrecio(double precio) {
        if (Double.isNaN(precio) || Double.isInfinite(precio) || precio < 0.0) {
            throw new IllegalArgumentException("El precio no puede ser negativo");
        }
    }

    public void validarStockDisponible(Producto producto, double cantidadRequerida) {
        validarCantidad(cantidadRequerida);
        if (producto == null || !producto.isActivo()) {
            throw new IllegalStateException("Producto inexistente o inactivo: " +
                (producto != null ? producto.getCodigo() : "desconocido"));
        }
        if (!producto.tieneStockSuficiente(cantidadRequerida)) {
            throw new IllegalStateException("Stock insuficiente para " + producto.getCodigo() +
                " (disponible: " + producto.getStockActual() + ", solicitado: " + cantidadRequerida + ")");
        }
    }
}
