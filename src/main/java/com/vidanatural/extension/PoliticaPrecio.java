package com.vidanatural.extension;

import com.vidanatural.model.Producto;

@FunctionalInterface
public interface PoliticaPrecio {
    double calcularPrecioUnitario(Producto producto, double cantidad);
}
