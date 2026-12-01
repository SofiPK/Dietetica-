package com.vidanatural.extension;

import com.vidanatural.model.Producto;

public class PoliticaPrecioEstandar implements PoliticaPrecio {
    @Override
    public double calcularPrecioUnitario(Producto producto, double cantidad) {
        return producto.getPrecioUnitario();
    }
}
